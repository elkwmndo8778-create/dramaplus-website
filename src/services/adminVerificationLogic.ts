import {
  AdminAccessLevel,
  AdminDenialReasonCode,
  AdminRole,
  AdminVerificationErrorCode,
} from '../types/adminAuth';

export type AdminFieldsEvaluation =
  | {
      ok: true;
      role: AdminRole;
      isPrimaryOwner: boolean;
    }
  | {
      ok: false;
      status: 'denied';
      denialReason: AdminDenialReasonCode;
    }
  | {
      ok: false;
      status: 'verificationError';
      errorCode: AdminVerificationErrorCode;
    };

export type ManagedUserEvaluation =
  | {
      ok: true;
      isSuspended: false;
    }
  | {
      ok: false;
      status: 'denied';
      denialReason: AdminDenialReasonCode;
    }
  | {
      ok: false;
      status: 'verificationError';
      errorCode: AdminVerificationErrorCode;
    };

export type OwnerGuardEvaluation =
  | {
      ok: true;
      accessLevel: Extract<AdminAccessLevel, 'primary_owner' | 'secondary_owner'>;
    }
  | {
      ok: false;
      status: 'denied';
      denialReason: AdminDenialReasonCode;
    }
  | {
      ok: false;
      status: 'verificationError';
      errorCode: AdminVerificationErrorCode;
    };

const MAX_ACTIVE_OWNERS = 5;

/**
 * Matches Android FirebaseCloudManager.kt parsing for `enabled`:
 * - Boolean true -> enabled
 * - String "true" (after trim, case-insensitive) -> enabled
 * - Number where toInt() == 1 (Math.trunc === 1 on finite numbers) -> enabled
 * - Anything else -> disabled
 */
export function parseAdminEnabled(value: unknown): boolean {
  if (typeof value === 'boolean') {
    return value === true;
  }
  if (typeof value === 'string') {
    return value.trim().toLowerCase() === 'true';
  }
  if (typeof value === 'number') {
    return Number.isFinite(value) && Math.trunc(value) === 1;
  }
  return false;
}

/**
 * Matches Android role normalization (trim + lowercase) without expanding allowed values.
 */
export function normalizeAdminRole(value: unknown): AdminRole | null {
  if (typeof value !== 'string') {
    return null;
  }
  const normalized = value.trim().toLowerCase();
  if (normalized === 'owner' || normalized === 'admin') {
    return normalized;
  }
  return null;
}

export function evaluateAdminDocumentFields(
  authUid: string,
  docData: Record<string, unknown> | undefined
): AdminFieldsEvaluation {
  if (!docData) {
    return {
      ok: false,
      status: 'denied',
      denialReason: 'ADMIN_DOC_NOT_FOUND',
    };
  }

  // If `uid` field exists on admins/{uid}, it must be a string matching Firebase Auth UID.
  if (
    Object.prototype.hasOwnProperty.call(docData, 'uid') &&
    docData.uid !== undefined &&
    docData.uid !== null
  ) {
    if (typeof docData.uid !== 'string') {
      return {
        ok: false,
        status: 'verificationError',
        errorCode: 'ADMIN_UID_INVALID_TYPE',
      };
    }
    if (docData.uid !== authUid) {
      return {
        ok: false,
        status: 'denied',
        denialReason: 'ADMIN_UID_MISMATCH',
      };
    }
  }

  if (!parseAdminEnabled(docData.enabled)) {
    return {
      ok: false,
      status: 'denied',
      denialReason: 'ADMIN_DISABLED',
    };
  }

  const role = normalizeAdminRole(docData.role);
  if (!role) {
    return {
      ok: false,
      status: 'denied',
      denialReason: 'ADMIN_ROLE_NOT_ALLOWED',
    };
  }

  const hasPrimaryFlag =
    Object.prototype.hasOwnProperty.call(docData, 'isPrimaryOwner') &&
    docData.isPrimaryOwner !== undefined;

  if (hasPrimaryFlag && typeof docData.isPrimaryOwner !== 'boolean') {
    return {
      ok: false,
      status: 'verificationError',
      errorCode: 'ADMIN_PRIMARY_FLAG_INVALID_TYPE',
    };
  }

  if (role === 'admin') {
    if (docData.isPrimaryOwner === true) {
      return {
        ok: false,
        status: 'denied',
        denialReason: 'ADMIN_PRIMARY_FLAG_CONFLICT',
      };
    }
    return {
      ok: true,
      role: 'admin',
      isPrimaryOwner: false,
    };
  }

  // role === 'owner' requires an explicit boolean `isPrimaryOwner`.
  if (typeof docData.isPrimaryOwner !== 'boolean') {
    return {
      ok: false,
      status: 'verificationError',
      errorCode: 'OWNER_PRIMARY_FLAG_MISSING_OR_INVALID',
    };
  }

  return {
    ok: true,
    role: 'owner',
    isPrimaryOwner: docData.isPrimaryOwner,
  };
}

/**
 * Evaluates a SUCCESSFUL server read of `managed_users/{uid}`.
 * - Non-existent doc is NOT treated as suspended (matches Android).
 * - If doc exists and `isSuspended === true` -> denied.
 * - If `isSuspended` is present with a non-boolean type -> verificationError (Fail Closed).
 */
export function evaluateManagedUserDocument(
  exists: boolean,
  docData: Record<string, unknown> | undefined
): ManagedUserEvaluation {
  if (!exists) {
    return { ok: true, isSuspended: false };
  }

  if (
    !docData ||
    !Object.prototype.hasOwnProperty.call(docData, 'isSuspended') ||
    docData.isSuspended === undefined
  ) {
    return { ok: true, isSuspended: false };
  }

  if (typeof docData.isSuspended !== 'boolean') {
    return {
      ok: false,
      status: 'verificationError',
      errorCode: 'MANAGED_USER_SUSPENDED_INVALID_TYPE',
    };
  }

  if (docData.isSuspended === true) {
    return {
      ok: false,
      status: 'denied',
      denialReason: 'USER_SUSPENDED',
    };
  }

  return { ok: true, isSuspended: false };
}

export function validateActiveOwnerUidsList(
  rawList: unknown,
  primaryOwnerUid: string
): { valid: true; uids: string[] } | { valid: false } {
  if (!Array.isArray(rawList)) {
    return { valid: false };
  }
  if (rawList.length < 1 || rawList.length > MAX_ACTIVE_OWNERS) {
    return { valid: false };
  }

  const normalized: string[] = [];
  const seen = new Set<string>();

  for (const item of rawList) {
    if (typeof item !== 'string') {
      return { valid: false };
    }
    const trimmed = item.trim();
    if (!trimmed || seen.has(trimmed)) {
      return { valid: false };
    }
    seen.add(trimmed);
    normalized.push(trimmed);
  }

  if (normalized[0] !== primaryOwnerUid) {
    return { valid: false };
  }

  return { valid: true, uids: normalized };
}

/**
 * Matches Android FirebaseCloudManager.kt owner_guard verification:
 * - Primary Owner (`primaryOwnerUid === authUid`):
 *   Requires `isPrimaryOwner === true`. Absence of `activeOwnerUids` is allowed.
 *   If `activeOwnerUids` is present, it must be valid (1..5 unique non-empty strings,
 *   first element === primaryOwnerUid) and contain `authUid`.
 * - Secondary Owner (`primaryOwnerUid !== authUid`):
 *   Requires `isPrimaryOwner === false`, a present & valid `activeOwnerUids` list
 *   (1..5 unique non-empty strings, first element === primaryOwnerUid), and `authUid` in the list.
 */
export function evaluateOwnerGuardForOwner(
  authUid: string,
  isPrimaryOwner: boolean,
  guardExists: boolean,
  guardData: Record<string, unknown> | undefined
): OwnerGuardEvaluation {
  if (!guardExists || !guardData) {
    return {
      ok: false,
      status: 'verificationError',
      errorCode: 'OWNER_GUARD_MISSING',
    };
  }

  const rawPrimaryUid = guardData.primaryOwnerUid;
  if (typeof rawPrimaryUid !== 'string' || rawPrimaryUid.trim().length === 0) {
    return {
      ok: false,
      status: 'verificationError',
      errorCode: 'OWNER_GUARD_INVALID_PRIMARY_UID',
    };
  }
  const primaryOwnerUid = rawPrimaryUid.trim();

  const hasActiveOwnerList =
    Object.prototype.hasOwnProperty.call(guardData, 'activeOwnerUids') &&
    guardData.activeOwnerUids !== undefined &&
    guardData.activeOwnerUids !== null;

  // Primary Owner branch
  if (primaryOwnerUid === authUid) {
    if (isPrimaryOwner !== true) {
      return {
        ok: false,
        status: 'denied',
        denialReason: 'OWNER_PRIMARY_MISMATCH',
      };
    }

    if (!hasActiveOwnerList) {
      return {
        ok: true,
        accessLevel: 'primary_owner',
      };
    }

    const listCheck = validateActiveOwnerUidsList(
      guardData.activeOwnerUids,
      primaryOwnerUid
    );
    if (!listCheck.valid) {
      return {
        ok: false,
        status: 'verificationError',
        errorCode: 'OWNER_GUARD_INVALID_ACTIVE_LIST',
      };
    }

    if (!listCheck.uids.includes(authUid)) {
      return {
        ok: false,
        status: 'denied',
        denialReason: 'OWNER_NOT_IN_ACTIVE_LIST',
      };
    }

    return {
      ok: true,
      accessLevel: 'primary_owner',
    };
  }

  // Secondary Owner branch (`primaryOwnerUid !== authUid`)
  if (isPrimaryOwner !== false) {
    return {
      ok: false,
      status: 'denied',
      denialReason: 'OWNER_PRIMARY_MISMATCH',
    };
  }

  if (!hasActiveOwnerList) {
    return {
      ok: false,
      status: 'denied',
      denialReason: 'SECONDARY_OWNER_REQUIRES_ACTIVE_LIST',
    };
  }

  const listCheck = validateActiveOwnerUidsList(
    guardData.activeOwnerUids,
    primaryOwnerUid
  );
  if (!listCheck.valid) {
    return {
      ok: false,
      status: 'verificationError',
      errorCode: 'OWNER_GUARD_INVALID_ACTIVE_LIST',
    };
  }

  if (!listCheck.uids.includes(authUid)) {
    return {
      ok: false,
      status: 'denied',
      denialReason: 'OWNER_NOT_IN_ACTIVE_LIST',
    };
  }

  return {
    ok: true,
    accessLevel: 'secondary_owner',
  };
}
