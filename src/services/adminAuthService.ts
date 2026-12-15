import {
  GoogleAuthProvider,
  User,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
} from 'firebase/auth';
import { Firestore, doc, getDocFromServer } from 'firebase/firestore';
import { getFirebaseClient } from '../lib/firebaseClient';
import {
  AdminAuthUserSnapshot,
  AdminVerificationErrorCode,
  AdminVerificationOutcome,
} from '../types/adminAuth';
import {
  evaluateAdminDocumentFields,
  evaluateManagedUserDocument,
  evaluateOwnerGuardForOwner,
} from './adminVerificationLogic';

export interface ServerDocSnapshot {
  exists: boolean;
  data: Record<string, unknown> | undefined;
}

export interface ServerDocumentReader {
  readDoc(collectionPath: string, docId: string): Promise<ServerDocSnapshot>;
}

const DEFAULT_SERVER_READ_TIMEOUT_MS = 10_000;

class VerificationTimeoutError extends Error {
  readonly code = 'verification-timeout';
  constructor(path: string, timeoutMs: number) {
    super(`Server read timed out after ${timeoutMs}ms for ${path}`);
    this.name = 'VerificationTimeoutError';
  }
}

export function toAuthUserSnapshot(user: User): AdminAuthUserSnapshot {
  return {
    uid: user.uid,
    email: user.email ?? null,
    emailVerified: Boolean(user.emailVerified),
    providerIds: Array.isArray(user.providerData)
      ? user.providerData
          .map((p) => p?.providerId)
          .filter((id): id is string => typeof id === 'string')
      : [],
  };
}

function extractErrorCode(err: unknown): string {
  if (err && typeof err === 'object' && 'code' in err) {
    const code = (err as { code?: unknown }).code;
    if (typeof code === 'string') {
      return code.toLowerCase();
    }
  }
  return '';
}

function extractErrorMessage(err: unknown): string {
  if (err instanceof Error && err.message) {
    return err.message;
  }
  return 'Unknown verification error';
}

function classifyDocumentReadError(
  err: unknown,
  permissionDeniedCode: AdminVerificationErrorCode,
  genericReadCode: AdminVerificationErrorCode
): { errorCode: AdminVerificationErrorCode; errorDetail: string } {
  const rawCode = extractErrorCode(err);
  if (rawCode === 'verification-timeout' || rawCode.includes('deadline-exceeded')) {
    return {
      errorCode: 'VERIFICATION_TIMEOUT',
      errorDetail: extractErrorMessage(err),
    };
  }
  if (rawCode.includes('permission-denied')) {
    return {
      errorCode: permissionDeniedCode,
      errorDetail: extractErrorMessage(err),
    };
  }
  return {
    errorCode: genericReadCode,
    errorDetail: extractErrorMessage(err),
  };
}

export function createFirestoreServerReader(
  db: Firestore,
  timeoutMs = DEFAULT_SERVER_READ_TIMEOUT_MS
): ServerDocumentReader {
  return {
    async readDoc(
      collectionPath: string,
      docId: string
    ): Promise<ServerDocSnapshot> {
      const ref = doc(db, collectionPath, docId);
      const path = `${collectionPath}/${docId}`;

      let timerId: ReturnType<typeof setTimeout> | undefined;
      try {
        const snapshot = await Promise.race([
          getDocFromServer(ref),
          new Promise<never>((_, reject) => {
            timerId = setTimeout(() => {
              reject(new VerificationTimeoutError(path, timeoutMs));
            }, timeoutMs);
          }),
        ]);

        return {
          exists: snapshot.exists(),
          data: snapshot.exists()
            ? (snapshot.data() as Record<string, unknown>)
            : undefined,
        };
      } finally {
        if (timerId !== undefined) {
          clearTimeout(timerId);
        }
      }
    },
  };
}

/**
 * Sequential Fail Closed verification (Read-Only):
 * 1. Read admins/{uid} from server -> validate uid, enabled, role, isPrimaryOwner.
 * 2. Read managed_users/{uid} from server -> any read error => verificationError (never assumed absent).
 * 3. If role === 'admin' -> verifiedAdmin(admin) WITHOUT requiring app_config/owner_guard.
 * 4. If role === 'owner' -> read app_config/owner_guard from server -> validate primary/secondary owner rules.
 *
 * Does NOT require emailVerified and does NOT restrict auth provider.
 * Performs ZERO account creation and ZERO Firestore writes.
 */
export async function verifyAdminSessionWithReader(
  authUser: AdminAuthUserSnapshot,
  reader: ServerDocumentReader
): Promise<AdminVerificationOutcome> {
  // Step 1: Read admins/{uid} from server
  let adminSnap: ServerDocSnapshot;
  try {
    adminSnap = await reader.readDoc('admins', authUser.uid);
  } catch (err) {
    const classified = classifyDocumentReadError(
      err,
      'ADMINS_PERMISSION_DENIED',
      'ADMINS_READ_ERROR'
    );
    return {
      status: 'verificationError',
      errorCode: classified.errorCode,
      errorDetail: classified.errorDetail,
    };
  }

  if (!adminSnap.exists) {
    return {
      status: 'denied',
      denialReason: 'ADMIN_DOC_NOT_FOUND',
    };
  }

  const adminEval = evaluateAdminDocumentFields(authUser.uid, adminSnap.data);
  if (!adminEval.ok) {
    if (adminEval.status === 'denied') {
      return {
        status: 'denied',
        denialReason: adminEval.denialReason,
      };
    }
    return {
      status: 'verificationError',
      errorCode: adminEval.errorCode,
    };
  }

  // Step 2: Read managed_users/{uid} from server
  let managedSnap: ServerDocSnapshot;
  try {
    managedSnap = await reader.readDoc('managed_users', authUser.uid);
  } catch (err) {
    // CRITICAL: A failed read of managed_users/{uid} MUST NEVER be treated as "document does not exist".
    const classified = classifyDocumentReadError(
      err,
      'MANAGED_USER_PERMISSION_DENIED',
      'MANAGED_USER_READ_ERROR'
    );
    return {
      status: 'verificationError',
      errorCode: classified.errorCode,
      errorDetail: classified.errorDetail,
    };
  }

  const managedEval = evaluateManagedUserDocument(
    managedSnap.exists,
    managedSnap.data
  );
  if (!managedEval.ok) {
    if (managedEval.status === 'denied') {
      return {
        status: 'denied',
        denialReason: managedEval.denialReason,
      };
    }
    return {
      status: 'verificationError',
      errorCode: managedEval.errorCode,
    };
  }

  // Step 3A: Standard active admin -> verified without requiring owner_guard read
  if (adminEval.role === 'admin') {
    return {
      status: 'verifiedAdmin',
      profile: {
        uid: authUser.uid,
        email: authUser.email,
        role: 'admin',
        accessLevel: 'admin',
        isOwner: false,
        isPrimaryOwner: false,
        isSecondaryOwner: false,
        ownerGuardChecked: false,
        verifiedAtIso: new Date().toISOString(),
      },
    };
  }

  // Step 3B: Owner role -> MUST read and verify app_config/owner_guard from server
  let ownerGuardSnap: ServerDocSnapshot;
  try {
    ownerGuardSnap = await reader.readDoc('app_config', 'owner_guard');
  } catch (err) {
    const classified = classifyDocumentReadError(
      err,
      'OWNER_GUARD_PERMISSION_DENIED',
      'OWNER_GUARD_READ_ERROR'
    );
    return {
      status: 'verificationError',
      errorCode: classified.errorCode,
      errorDetail: classified.errorDetail,
    };
  }

  const ownerEval = evaluateOwnerGuardForOwner(
    authUser.uid,
    adminEval.isPrimaryOwner,
    ownerGuardSnap.exists,
    ownerGuardSnap.data
  );
  if (!ownerEval.ok) {
    if (ownerEval.status === 'denied') {
      return {
        status: 'denied',
        denialReason: ownerEval.denialReason,
      };
    }
    return {
      status: 'verificationError',
      errorCode: ownerEval.errorCode,
    };
  }

  return {
    status: 'verifiedAdmin',
    profile: {
      uid: authUser.uid,
      email: authUser.email,
      role: 'owner',
      accessLevel: ownerEval.accessLevel,
      isOwner: true,
      isPrimaryOwner: ownerEval.accessLevel === 'primary_owner',
      isSecondaryOwner: ownerEval.accessLevel === 'secondary_owner',
      ownerGuardChecked: true,
      verifiedAtIso: new Date().toISOString(),
    },
  };
}

export async function verifyAdminSession(
  user: User
): Promise<AdminVerificationOutcome> {
  const client = getFirebaseClient();
  if (!client.configured || !client.db) {
    return {
      status: 'verificationError',
      errorCode: 'FIREBASE_NOT_CONFIGURED',
      errorDetail: `Missing environment keys: ${client.missingKeys.join(', ')}`,
    };
  }

  const reader = createFirestoreServerReader(client.db);
  return verifyAdminSessionWithReader(toAuthUserSnapshot(user), reader);
}

export interface AuthSignInErrorClassification {
  cancelled: boolean;
  errorCode: string | null;
}

const POPUP_CANCELLED_CODES = new Set([
  'auth/popup-closed-by-user',
  'auth/cancelled-popup-request',
]);

/**
 * Classifies Firebase Auth sign-in errors so user popup cancellation does not
 * surface as a misleading error while real auth failures remain visible.
 */
export function classifyAuthSignInError(
  err: unknown
): AuthSignInErrorClassification {
  const code =
    err && typeof err === 'object' && 'code' in err && typeof (err as { code?: unknown }).code === 'string'
      ? String((err as { code: string }).code).trim().toLowerCase()
      : err instanceof Error && err.message === 'FIREBASE_NOT_CONFIGURED'
        ? 'firebase/not-configured'
        : 'auth/unknown';

  if (POPUP_CANCELLED_CODES.has(code)) {
    return {
      cancelled: true,
      errorCode: null,
    };
  }

  return {
    cancelled: false,
    errorCode: code,
  };
}

/**
 * Existing-account Email/Password sign-in ONLY. Never creates accounts and never writes to Firestore.
 */
export async function signInAdminWithEmail(
  email: string,
  password: string
): Promise<void> {
  const client = getFirebaseClient();
  if (!client.configured || !client.auth) {
    throw new Error('FIREBASE_NOT_CONFIGURED');
  }
  await signInWithEmailAndPassword(client.auth, email.trim(), password);
}

/**
 * Google Sign-In via GoogleAuthProvider + signInWithPopup.
 * Prompts explicit Google account selection. Never creates admin documents and never
 * grants admin privileges on its own — full Fail Closed Firestore verification still runs
 * on auth.uid after authentication succeeds.
 */
export async function signInAdminWithGoogle(): Promise<void> {
  const client = getFirebaseClient();
  if (!client.configured || !client.auth) {
    throw new Error('FIREBASE_NOT_CONFIGURED');
  }
  if (typeof window === 'undefined' || typeof window.open !== 'function') {
    const unsupportedErr = Object.assign(
      new Error('Popup sign-in is not supported in this browser environment.'),
      { code: 'auth/operation-not-supported-in-this-environment' }
    );
    throw unsupportedErr;
  }

  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: 'select_account' });
  await signInWithPopup(client.auth, provider);
}

export async function signOutAdmin(): Promise<void> {
  const client = getFirebaseClient();
  if (!client.configured || !client.auth) {
    return;
  }
  await signOut(client.auth);
}
