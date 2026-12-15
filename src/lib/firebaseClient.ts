import { FirebaseApp, getApp, getApps, initializeApp } from 'firebase/app';
import { Auth, getAuth } from 'firebase/auth';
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

function readEnvMap(): Record<string, string | undefined> {
  try {
    const meta = import.meta as unknown as {
      env?: Record<string, string | undefined>;
    };
    return meta.env ?? {};
  } catch {
    return {};
  }
}

function readTrimmed(
  env: Record<string, string | undefined>,
  key: string
): string {
  const value = env[key];
  return typeof value === 'string' ? value.trim() : '';
}

export function readFirebaseWebConfig(): {
  config: FirebaseWebConfig | null;
  missingKeys: string[];
} {
  const env = readEnvMap();
  const missingKeys: string[] = [];

  for (const key of REQUIRED_ENV_KEYS) {
    if (!readTrimmed(env, key)) {
      missingKeys.push(key);
    }
  }

  if (missingKeys.length > 0) {
    return { config: null, missingKeys };
  }

  const storageBucket = readTrimmed(env, 'VITE_FIREBASE_STORAGE_BUCKET');
  const messagingSenderId = readTrimmed(
    env,
    'VITE_FIREBASE_MESSAGING_SENDER_ID'
  );
  const databaseId = readTrimmed(env, 'VITE_FIREBASE_DATABASE_ID');

  return {
    missingKeys: [],
    config: {
      apiKey: readTrimmed(env, 'VITE_FIREBASE_API_KEY'),
      authDomain: readTrimmed(env, 'VITE_FIREBASE_AUTH_DOMAIN'),
      projectId: readTrimmed(env, 'VITE_FIREBASE_PROJECT_ID'),
      appId: readTrimmed(env, 'VITE_FIREBASE_APP_ID'),
      ...(storageBucket ? { storageBucket } : {}),
      ...(messagingSenderId ? { messagingSenderId } : {}),
      ...(databaseId ? { databaseId } : {}),
    },
  };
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
      app: null,
      auth: null,
      db: null,
      projectId: null,
    };
    return cachedHandle;
  }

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

  const auth = getAuth(app);
  const db = resolveFirestoreInstance(app, config.databaseId);

  cachedHandle = {
    configured: true,
    missingKeys: [],
    app,
    auth,
    db,
    projectId: config.projectId,
  };

  return cachedHandle;
}
