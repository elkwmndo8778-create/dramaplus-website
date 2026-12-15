import { useCallback, useEffect, useRef, useState } from 'react';
import { onAuthStateChanged, User } from 'firebase/auth';
import { getFirebaseClient } from '../lib/firebaseClient';
import {
  classifyAuthSignInError,
  signInAdminWithEmail,
  signInAdminWithGoogle,
  signOutAdmin,
  toAuthUserSnapshot,
  verifyAdminSession,
} from '../services/adminAuthService';
import { AdminSessionState } from '../types/adminAuth';

const AUTH_BOOTSTRAP_TIMEOUT_MS = 10_000;

function createInitialState(): AdminSessionState {
  const client = getFirebaseClient();
  if (!client.configured) {
    if (client.initError) {
      return {
        status: 'verificationError',
        authUser: null,
        verifiedProfile: null,
        denialReason: null,
        errorCode: 'FIREBASE_INIT_ERROR',
        errorDetail: client.initError,
        isConfigured: false,
        missingConfigKeys: [],
      };
    }
    return {
      status: 'verificationError',
      authUser: null,
      verifiedProfile: null,
      denialReason: null,
      errorCode: 'FIREBASE_NOT_CONFIGURED',
      errorDetail: `Missing env keys: ${client.missingKeys.join(', ')}`,
      isConfigured: false,
      missingConfigKeys: client.missingKeys,
    };
  }

  return {
    status: 'checking',
    authUser: null,
    verifiedProfile: null,
    denialReason: null,
    errorCode: null,
    errorDetail: null,
    isConfigured: true,
    missingConfigKeys: [],
  };
}

/**
 * Manages Firebase Auth + Firestore server-verified admin session strictly in React memory.
 * Never persists admin roles, verification outcomes, or privileges to localStorage or sessionStorage.
 */
export function useAdminSession() {
  const [session, setSession] = useState<AdminSessionState>(createInitialState);
  const [signInMethodBusy, setSignInMethodBusy] = useState<
    'email' | 'google' | null
  >(null);
  const [signInError, setSignInError] = useState<string | null>(null);
  const [listenerEpoch, setListenerEpoch] = useState(0);

  const runCounterRef = useRef(0);
  const currentUserRef = useRef<User | null>(null);

  const runVerification = useCallback(async (user: User) => {
    const runId = ++runCounterRef.current;
    const snapshot = toAuthUserSnapshot(user);

    // Explicit transitional state: authenticated in Firebase Auth, NOT yet verified for admin access.
    setSession({
      status: 'authenticated',
      authUser: snapshot,
      verifiedProfile: null,
      denialReason: null,
      errorCode: null,
      errorDetail: null,
      isConfigured: true,
      missingConfigKeys: [],
    });

    const outcome = await verifyAdminSession(user);

    // Discard stale verification results if auth state changed mid-flight.
    if (runId !== runCounterRef.current) {
      return;
    }

    if (outcome.status === 'verifiedAdmin') {
      setSession({
        status: 'verifiedAdmin',
        authUser: snapshot,
        verifiedProfile: outcome.profile,
        denialReason: null,
        errorCode: null,
        errorDetail: null,
        isConfigured: true,
        missingConfigKeys: [],
      });
      return;
    }

    if (outcome.status === 'denied') {
      setSession({
        status: 'denied',
        authUser: snapshot,
        verifiedProfile: null,
        denialReason: outcome.denialReason,
        errorCode: null,
        errorDetail: null,
        isConfigured: true,
        missingConfigKeys: [],
      });
      return;
    }

    setSession({
      status: 'verificationError',
      authUser: snapshot,
      verifiedProfile: null,
      denialReason: null,
      errorCode: outcome.errorCode,
      errorDetail: outcome.errorDetail ?? null,
      isConfigured: true,
      missingConfigKeys: [],
    });
  }, []);

  useEffect(() => {
    const client = getFirebaseClient();
    if (!client.configured || !client.auth) {
      setSession(
        client.initError
          ? {
              status: 'verificationError',
              authUser: null,
              verifiedProfile: null,
              denialReason: null,
              errorCode: 'FIREBASE_INIT_ERROR',
              errorDetail: client.initError,
              isConfigured: false,
              missingConfigKeys: [],
            }
          : {
              status: 'verificationError',
              authUser: null,
              verifiedProfile: null,
              denialReason: null,
              errorCode: 'FIREBASE_NOT_CONFIGURED',
              errorDetail: `Missing env keys: ${client.missingKeys.join(', ')}`,
              isConfigured: false,
              missingConfigKeys: client.missingKeys,
            }
      );
      return;
    }

    let authResolved = false;
    const bootstrapTimer = setTimeout(() => {
      if (authResolved) {
        return;
      }
      runCounterRef.current += 1;
      setSession({
        status: 'verificationError',
        authUser: null,
        verifiedProfile: null,
        denialReason: null,
        errorCode: 'VERIFICATION_TIMEOUT',
        errorDetail: 'Timed out waiting for Firebase Auth session state.',
        isConfigured: true,
        missingConfigKeys: [],
      });
    }, AUTH_BOOTSTRAP_TIMEOUT_MS);

    const unsubscribe = onAuthStateChanged(
      client.auth,
      (user) => {
        authResolved = true;
        clearTimeout(bootstrapTimer);
        currentUserRef.current = user;
        if (!user) {
          runCounterRef.current += 1;
          setSession({
            status: 'unauthenticated',
            authUser: null,
            verifiedProfile: null,
            denialReason: null,
            errorCode: null,
            errorDetail: null,
            isConfigured: true,
            missingConfigKeys: [],
          });
          return;
        }
        void runVerification(user);
      },
      (err) => {
        authResolved = true;
        clearTimeout(bootstrapTimer);
        runCounterRef.current += 1;
        setSession({
          status: 'verificationError',
          authUser: null,
          verifiedProfile: null,
          denialReason: null,
          errorCode: 'UNKNOWN_ERROR',
          errorDetail: err?.message ?? 'Auth listener failed',
          isConfigured: true,
          missingConfigKeys: [],
        });
      }
    );

    return () => {
      authResolved = true;
      clearTimeout(bootstrapTimer);
      runCounterRef.current += 1;
      unsubscribe();
    };
  }, [runVerification, listenerEpoch]);

  const signIn = useCallback(async (email: string, password: string) => {
    setSignInError(null);
    setSignInMethodBusy('email');
    try {
      await signInAdminWithEmail(email, password);
    } catch (err) {
      const classified = classifyAuthSignInError(err);
      if (!classified.cancelled) {
        setSignInError(classified.errorCode);
      }
    } finally {
      setSignInMethodBusy(null);
    }
  }, []);

  const signInWithGoogle = useCallback(async () => {
    setSignInError(null);
    setSignInMethodBusy('google');
    try {
      await signInAdminWithGoogle();
    } catch (err) {
      const classified = classifyAuthSignInError(err);
      // Graceful cancellation: closing the Google popup does not display a misleading error.
      if (!classified.cancelled) {
        setSignInError(classified.errorCode);
      }
    } finally {
      setSignInMethodBusy(null);
    }
  }, []);

  const revalidate = useCallback(async () => {
    const user = currentUserRef.current;
    if (!user) {
      setSession((prev) => ({
        ...prev,
        status: 'checking',
        verifiedProfile: null,
        denialReason: null,
        errorCode: null,
        errorDetail: null,
      }));
      setListenerEpoch((prev) => prev + 1);
      return;
    }
    setSession((prev) => ({
      ...prev,
      status: 'checking',
      verifiedProfile: null,
      denialReason: null,
      errorCode: null,
      errorDetail: null,
    }));
    await runVerification(user);
  }, [runVerification]);

  const logout = useCallback(async () => {
    setSignInError(null);
    runCounterRef.current += 1;
    currentUserRef.current = null;
    await signOutAdmin();
  }, []);

  return {
    session,
    signIn,
    signInWithGoogle,
    signInBusy: signInMethodBusy !== null,
    signInMethodBusy,
    signInError,
    revalidate,
    logout,
  };
}
