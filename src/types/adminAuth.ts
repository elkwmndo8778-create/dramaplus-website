export type AdminSessionStatus =
  | 'unauthenticated'
  | 'checking'
  | 'authenticated'
  | 'verifiedAdmin'
  | 'denied'
  | 'verificationError';

export type AdminRole = 'admin' | 'owner';

export type AdminAccessLevel = 'primary_owner' | 'secondary_owner' | 'admin';

export type AdminDenialReasonCode =
  | 'ADMIN_DOC_NOT_FOUND'
  | 'ADMIN_UID_MISMATCH'
  | 'ADMIN_DISABLED'
  | 'ADMIN_ROLE_NOT_ALLOWED'
  | 'ADMIN_PRIMARY_FLAG_CONFLICT'
  | 'USER_SUSPENDED'
  | 'OWNER_PRIMARY_MISMATCH'
  | 'SECONDARY_OWNER_REQUIRES_ACTIVE_LIST'
  | 'OWNER_NOT_IN_ACTIVE_LIST';

export type AdminVerificationErrorCode =
  | 'FIREBASE_NOT_CONFIGURED'
  | 'FIREBASE_INIT_ERROR'
  | 'ADMINS_READ_ERROR'
  | 'ADMINS_PERMISSION_DENIED'
  | 'MANAGED_USER_READ_ERROR'
  | 'MANAGED_USER_PERMISSION_DENIED'
  | 'OWNER_GUARD_READ_ERROR'
  | 'OWNER_GUARD_PERMISSION_DENIED'
  | 'OWNER_GUARD_MISSING'
  | 'OWNER_GUARD_INVALID_PRIMARY_UID'
  | 'OWNER_GUARD_INVALID_ACTIVE_LIST'
  | 'ADMIN_UID_INVALID_TYPE'
  | 'ADMIN_PRIMARY_FLAG_INVALID_TYPE'
  | 'OWNER_PRIMARY_FLAG_MISSING_OR_INVALID'
  | 'MANAGED_USER_SUSPENDED_INVALID_TYPE'
  | 'VERIFICATION_TIMEOUT'
  | 'UNKNOWN_ERROR';

export interface AdminAuthUserSnapshot {
  uid: string;
  email: string | null;
  emailVerified: boolean;
  providerIds: string[];
}

export interface VerifiedAdminProfile {
  uid: string;
  email: string | null;
  role: AdminRole;
  accessLevel: AdminAccessLevel;
  isOwner: boolean;
  isPrimaryOwner: boolean;
  isSecondaryOwner: boolean;
  ownerGuardChecked: boolean;
  verifiedAtIso: string;
}

export type AdminVerificationOutcome =
  | {
      status: 'verifiedAdmin';
      profile: VerifiedAdminProfile;
    }
  | {
      status: 'denied';
      denialReason: AdminDenialReasonCode;
    }
  | {
      status: 'verificationError';
      errorCode: AdminVerificationErrorCode;
      errorDetail?: string;
    };

export interface AdminSessionState {
  status: AdminSessionStatus;
  authUser: AdminAuthUserSnapshot | null;
  verifiedProfile: VerifiedAdminProfile | null;
  denialReason: AdminDenialReasonCode | null;
  errorCode: AdminVerificationErrorCode | null;
  errorDetail: string | null;
  isConfigured: boolean;
  missingConfigKeys: string[];
}
