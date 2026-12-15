import { FirebaseApp, getApp, getApps, initializeApp } from 'firebase/app';
import {
  Auth,
  browserLocalPersistence,
  browserPopupRedirectResolver,
  browserSessionPersistence,
  getAuth,
  indexedDBLocalPersistence,
  initializeAuth,
  inMemoryPersistence,
} from 'firebase/auth';
import {
  Firestore,
  getFirestore,
  initializeFirestore,
  memoryLocalCache,
} from 'firebase/firestore';

export interface FirebaseWebConfig {
  apiKey: string;
  authDomain: string;
  projectId: string;
  storageBucket?: string;
  messagingSenderId?: string;
  appId: string;
  databaseId?: string;
}

export interface FirebaseClientHandle {
  configured: boolean;
  missingKeys: string[];
  initError: string | null;
  app: FirebaseApp | null;
  auth: Auth | null;
  db: Firestore | null;
  projectId: string | null;
}

const REQUIRED_ENV_KEYS = [
  'VITE_FIREBASE_API_KEY',
  'VITE_FIREBASE_AUTH_DOMAIN',
  'VITE_FIREBASE_PROJECT_ID',
  'VITE_FIREBASE_APP_ID',
] as const;

let cachedHandle: FirebaseClientHandle | null = null;

function readTrimmedEnvValue(getter: () => unknown): string {
  try {
    const value = getter();
    return typeof value === 'string' ? value.trim() : '';
  } catch {
    return '';
  }
}

export function readFirebaseWebConfig(): {
  config: FirebaseWebConfig | null;
  missingKeys: string[];
} {
  // Direct static Vite env accesses so Vite injects/replaces values in both Dev Preview and Production Build.
  const apiKey = readTrimmedEnvValue(() => import.meta.env.VITE_FIREBASE_API_KEY);
  const authDomain = readTrimmedEnvValue(
    () => import.meta.env.VITE_FIREBASE_AUTH_DOMAIN
  );
  const projectId = readTrimmedEnvValue(
    () => import.meta.env.VITE_FIREBASE_PROJECT_ID
  );
  const appId = readTrimmedEnvValue(() => import.meta.env.VITE_FIREBASE_APP_ID);
  const storageBucket = readTrimmedEnvValue(
    () => import.meta.env.VITE_FIREBASE_STORAGE_BUCKET
  );
  const messagingSenderId = readTrimmedEnvValue(
    () => import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID
  );
  const databaseId = readTrimmedEnvValue(
    () => import.meta.env.VITE_FIREBASE_DATABASE_ID
  );

  const requiredValues: Record<(typeof REQUIRED_ENV_KEYS)[number], string> = {
    VITE_FIREBASE_API_KEY: apiKey,
    VITE_FIREBASE_AUTH_DOMAIN: authDomain,
    VITE_FIREBASE_PROJECT_ID: projectId,
    VITE_FIREBASE_APP_ID: appId,
  };

  const missingKeys: string[] = [];
  for (const key of REQUIRED_ENV_KEYS) {
    if (!requiredValues[key]) {
      missingKeys.push(key);
    }
  }

  if (missingKeys.length > 0) {
    return { config: null, missingKeys };
  }

  return {
    missingKeys: [],
    config: {
      apiKey,
      authDomain,
      projectId,
      appId,
      ...(storageBucket ? { storageBucket } : {}),
      ...(messagingSenderId ? { messagingSenderId } : {}),
      ...(databaseId ? { databaseId } : {}),
    },
  };
}

function resolveAuthInstance(app: FirebaseApp): Auth {
  try {
    // Prefer IndexedDB/local persistence in normal tabs, gracefully degrading to session/memory
    // persistence when running inside restricted cross-origin Preview iframes.
    return initializeAuth(app, {
      persistence: [
        indexedDBLocalPersistence,
        browserLocalPersistence,
        browserSessionPersistence,
        inMemoryPersistence,
      ],
      popupRedirectResolver: browserPopupRedirectResolver,
    });
  } catch {
    return getAuth(app);
  }
}

function resolveFirestoreInstance(
  app: FirebaseApp,
  databaseId?: string
): Firestore {
  try {
    // Use memory-only cache so revoked or disabled admin permissions are never served from persistent IndexedDB cache.
    return databaseId
      ? initializeFirestore(app, { localCache: memoryLocalCache() }, databaseId)
      : initializeFirestore(app, { localCache: memoryLocalCache() });
  } catch {
    return databaseId ? getFirestore(app, databaseId) : getFirestore(app);
  }
}

export function getFirebaseClient(): FirebaseClientHandle {
  if (cachedHandle) {
    return cachedHandle;
  }

  const { config, missingKeys } = readFirebaseWebConfig();
  if (!config) {
    cachedHandle = {
      configured: false,
      missingKeys,
      initError: null,
      app: null,
      auth: null,
      db: null,
      projectId: null,
    };
    return cachedHandle;
  }

  try {
    const app =
      getApps().length > 0
        ? getApp()
        : initializeApp({
            apiKey: config.apiKey,
            authDomain: config.authDomain,
            projectId: config.projectId,
            appId: config.appId,
            ...(config.storageBucket ? { storageBucket: config.storageBucket } : {}),
            ...(config.messagingSenderId
              ? { messagingSenderId: config.messagingSenderId }
              : {}),
          });

    const auth = resolveAuthInstance(app);
    const db = resolveFirestoreInstance(app, config.databaseId);

    cachedHandle = {
      configured: true,
      missingKeys: [],
      initError: null,
      app,
      auth,
      db,
      projectId: config.projectId,
    };
    return cachedHandle;
  } catch (err) {
    const initError =
      err instanceof Error && err.message
        ? err.message
        : 'Failed to initialize Firebase Web SDK';
    return {
      configured: false,
      missingKeys: [],
      initError,
      app: null,
      auth: null,
      db: null,
      projectId: config.projectId,
    };
  }
}
