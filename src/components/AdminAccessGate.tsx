import React, { useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  ArrowRight,
  Loader2,
  Lock,
  LogOut,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
} from 'lucide-react';
import { useAdminSession } from '../hooks/useAdminSession';
import {
  AdminDenialReasonCode,
  AdminVerificationErrorCode,
  VerifiedAdminProfile,
} from '../types/adminAuth';
import { Language } from '../types/drama';

interface AdminAccessGateProps {
  lang: Language;
  onBackToSite: () => void;
  children: (ctx: {
    profile: VerifiedAdminProfile;
    onRevalidate: () => Promise<void>;
    onLogout: () => Promise<void>;
  }) => React.ReactNode;
}

const DENIAL_MESSAGES: Record<
  AdminDenialReasonCode,
  { ar: string; en: string }
> = {
  ADMIN_DOC_NOT_FOUND: {
    ar: 'هذا الحساب غير مسجّل ضمن الإداريين المصرح لهم.',
    en: 'This account is not registered as an authorized administrator.',
  },
  ADMIN_UID_MISMATCH: {
    ar: 'تم رفض الدخول بسبب عدم تطابق معرّف الحساب مع وثيقة الإدارة.',
    en: 'Access denied due to an account UID mismatch in the admin record.',
  },
  ADMIN_DISABLED: {
    ar: 'حساب الإدارة معطّل حالياً ولا يملك صلاحية الدخول.',
    en: 'This administrator account is currently disabled.',
  },
  ADMIN_ROLE_NOT_ALLOWED: {
    ar: 'الدور المسند لهذا الحساب غير مخوّل لدخول لوحة الإدارة.',
    en: 'The role assigned to this account is not permitted to access the admin portal.',
  },
  ADMIN_PRIMARY_FLAG_CONFLICT: {
    ar: 'تم رفض الدخول بسبب تضارب في علامات الصلاحية داخل وثيقة الإدارة.',
    en: 'Access denied due to conflicting privilege flags in the admin record.',
  },
  USER_SUSPENDED: {
    ar: 'هذا الحساب موقوف حالياً ولا يمكنه دخول لوحة الإدارة.',
    en: 'This account is currently suspended and cannot access the admin portal.',
  },
  OWNER_PRIMARY_MISMATCH: {
    ar: 'تم رفض الدخول بسبب تضارب هوية المالك مع وثيقة الحماية.',
    en: 'Access denied due to an owner identity mismatch with the owner guard record.',
  },
  SECONDARY_OWNER_REQUIRES_ACTIVE_LIST: {
    ar: 'تعذّر اعتماد المالك الثانوي لعدم وجود قائمة ملاك نشطين صالحة.',
    en: 'Secondary owner access denied because no valid active owners list is present.',
  },
  OWNER_NOT_IN_ACTIVE_LIST: {
    ar: 'حساب المالك غير مدرج ضمن قائمة الملاك النشطين.',
    en: 'This owner account is not listed in the active owners registry.',
  },
};

const ERROR_MESSAGES: Record<
  AdminVerificationErrorCode,
  { ar: string; en: string }
> = {
  FIREBASE_NOT_CONFIGURED: {
    ar: 'إعدادات Firebase Web غير مكتملة في متغيرات البيئة. تم منع الدخول تلقائياً (Fail Closed).',
    en: 'Firebase Web environment variables are incomplete. Access is blocked (Fail Closed).',
  },
  FIREBASE_INIT_ERROR: {
    ar: 'تعذّر تهيئة Firebase Web SDK في بيئة المتصفح الحالية. تم منع الدخول تلقائياً (Fail Closed).',
    en: 'Failed to initialize Firebase Web SDK in this browser environment. Access is blocked (Fail Closed).',
  },
  ADMINS_PERMISSION_DENIED: {
    ar: 'رفض الخادم قراءة وثيقة الإدارة (PERMISSION_DENIED). قد تختلف قواعد Firestore المنشورة عن الملف المرجعي.',
    en: 'Firestore denied reading the admin record (PERMISSION_DENIED). Deployed rules may differ from the reference file.',
  },
  ADMINS_READ_ERROR: {
    ar: 'تعذّر قراءة وثيقة الإدارة من الخادم. يرجى التحقق من الاتصال والمحاولة مجدداً.',
    en: 'Failed to read the admin record from the server. Check your connection and retry.',
  },
  MANAGED_USER_PERMISSION_DENIED: {
    ar: 'رفض الخادم قراءة سجل حالة الحساب (PERMISSION_DENIED). لا يُسمح بالدخول قبل التحقق الكامل.',
    en: 'Firestore denied reading the account status record (PERMISSION_DENIED). Access remains blocked.',
  },
  MANAGED_USER_READ_ERROR: {
    ar: 'تعذّر التحقق من حالة تعليق الحساب من الخادم. تم منع الدخول مؤقتاً.',
    en: 'Unable to verify account suspension status from the server. Access is temporarily blocked.',
  },
  OWNER_GUARD_PERMISSION_DENIED: {
    ar: 'رفض الخادم قراءة وثيقة حماية المالك (PERMISSION_DENIED). قد تحتاج قواعد Firestore المنشورة إلى مراجعة.',
    en: 'Firestore denied reading the owner guard record (PERMISSION_DENIED). Deployed rules may need review.',
  },
  OWNER_GUARD_READ_ERROR: {
    ar: 'تعذّر قراءة وثيقة حماية المالك من الخادم. تم منع الدخول مؤقتاً.',
    en: 'Unable to read the owner guard record from the server. Access is temporarily blocked.',
  },
  OWNER_GUARD_MISSING: {
    ar: 'وثيقة حماية المالك غير موجودة على الخادم. تم منع الدخول تلقائياً.',
    en: 'The owner guard document is missing on the server. Access is blocked.',
  },
  OWNER_GUARD_INVALID_PRIMARY_UID: {
    ar: 'بيانات المالك الأساسي في وثيقة الحماية غير صالحة. تم منع الدخول تلقائياً.',
    en: 'The primary owner identifier in the owner guard record is invalid. Access is blocked.',
  },
  OWNER_GUARD_INVALID_ACTIVE_LIST: {
    ar: 'قائمة الملاك النشطين في وثيقة الحماية غير صالحة أو مخالفة للقيود. تم منع الدخول تلقائياً.',
    en: 'The active owners list in the owner guard record is malformed or violates constraints. Access is blocked.',
  },
  ADMIN_UID_INVALID_TYPE: {
    ar: 'نوع حقل المعرّف في وثيقة الإدارة غير صالح. تم منع الدخول تلقائياً.',
    en: 'The UID field type in the admin record is invalid. Access is blocked.',
  },
  ADMIN_PRIMARY_FLAG_INVALID_TYPE: {
    ar: 'نوع حقل المالك الأساسي في وثيقة الإدارة غير صالح. تم منع الدخول تلقائياً.',
    en: 'The primary owner flag type in the admin record is invalid. Access is blocked.',
  },
  OWNER_PRIMARY_FLAG_MISSING_OR_INVALID: {
    ar: 'حقل المالك الأساسي مفقود أو غير صالح لحساب المالك. تم منع الدخول تلقائياً.',
    en: 'The primary owner flag is missing or invalid for this owner account. Access is blocked.',
  },
  MANAGED_USER_SUSPENDED_INVALID_TYPE: {
    ar: 'نوع حقل التعليق في سجل المستخدم غير صالح. تم منع الدخول تلقائياً.',
    en: 'The suspension flag type in the managed user record is invalid. Access is blocked.',
  },
  VERIFICATION_TIMEOUT: {
    ar: 'انتهت مهلة التحقق من الخادم. تم منع الدخول مؤقتاً لحين استقرار الاتصال.',
    en: 'Server verification timed out. Access is temporarily blocked until connectivity is restored.',
  },
  UNKNOWN_ERROR: {
    ar: 'حدث خطأ غير متوقع أثناء التحقق من الصلاحيات. تم منع الدخول تلقائياً.',
    en: 'An unexpected error occurred during permission verification. Access is blocked.',
  },
};

function formatSignInError(code: string, isAr: boolean): string {
  if (
    code.includes('invalid-credential') ||
    code.includes('wrong-password') ||
    code.includes('user-not-found')
  ) {
    return isAr
      ? 'بيانات تسجيل الدخول غير صحيحة.'
      : 'Invalid sign-in credentials.';
  }
  if (code.includes('popup-blocked')) {
    return isAr
      ? 'تم حظر نافذة تسجيل الدخول المنبثقة من المتصفح. يرجى السماح بالنوافذ المنبثقة ثم المحاولة مجدداً.'
      : 'The sign-in popup was blocked by your browser. Please allow popups and try again.';
  }
  if (code.includes('unauthorized-domain')) {
    return isAr
      ? 'هذا النطاق غير مضاف ضمن النطاقات المصرح بها (Authorized Domains) في Firebase Authentication.'
      : 'This domain is not listed in Firebase Authentication Authorized Domains.';
  }
  if (code.includes('operation-not-supported-in-this-environment')) {
    return isAr
      ? 'بيئة المتصفح الحالية لا تدعم نافذة تسجيل الدخول المنبثقة لحساب Google.'
      : 'This browser environment does not support popup sign-in for Google.';
  }
  if (code.includes('account-exists-with-different-credential')) {
    return isAr
      ? 'هذا الحساب مرتبط بمزوّد تسجيل دخول مختلف في Firebase Authentication.'
      : 'This account is linked to a different sign-in provider in Firebase Authentication.';
  }
  if (code.includes('operation-not-allowed')) {
    return isAr
      ? 'طريقة تسجيل الدخول هذه غير مفعّلة حالياً في Firebase Authentication.'
      : 'This sign-in method is not currently enabled in Firebase Authentication.';
  }
  if (code.includes('too-many-requests')) {
    return isAr
      ? 'تم تجاوز عدد المحاولات المسموح بها مؤقتاً. يرجى المحاولة لاحقاً.'
      : 'Too many sign-in attempts. Please try again later.';
  }
  if (code.includes('network-request-failed')) {
    return isAr
      ? 'تعذّر الاتصال بالخادم. تحقق من اتصالك بالإنترنت.'
      : 'Network error. Please check your internet connection.';
  }
  return isAr
    ? 'تعذّر تسجيل الدخول. تحقق من بيانات الحساب وحاول مرة أخرى.'
    : 'Unable to sign in. Please verify your account credentials and try again.';
}

export const AdminAccessGate: React.FC<AdminAccessGateProps> = ({
  lang,
  onBackToSite,
  children,
}) => {
  const {
    session,
    signIn,
    signInWithGoogle,
    signInBusy,
    signInMethodBusy,
    signInError,
    revalidate,
    logout,
  } = useAdminSession();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  const isAr = lang === 'ar';
  const BackIcon = isAr ? ArrowRight : ArrowLeft;

  // Fail Closed: ONLY verifiedAdmin with a populated in-memory profile may render protected admin UI.
  if (session.status === 'verifiedAdmin' && session.verifiedProfile) {
    return (
      <>
        {children({
          profile: session.verifiedProfile,
          onRevalidate: revalidate,
          onLogout: logout,
        })}
      </>
    );
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!email.trim() || !password) return;
    await signIn(email, password);
  };

  return (
    <section
      dir={isAr ? 'rtl' : 'ltr'}
      className="max-w-[540px] mx-auto px-4 py-12 sm:py-16"
    >
      <div className="rounded-3xl bg-[#11060B] border border-[#2D111C] shadow-[0_24px_64px_rgba(0,0,0,0.65)] p-6 sm:p-8 space-y-6">
        <div className="flex items-center justify-between gap-3 border-b border-[#251018] pb-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-[#240B14] border border-[#4A1728] flex items-center justify-center text-[#F87171]">
              {session.status === 'denied' ? (
                <ShieldAlert className="w-5 h-5" />
              ) : session.status === 'verificationError' ? (
                <AlertTriangle className="w-5 h-5" />
              ) : session.status === 'checking' ||
                session.status === 'authenticated' ? (
                <ShieldCheck className="w-5 h-5" />
              ) : (
                <Lock className="w-5 h-5" />
              )}
            </div>
            <div>
              <h1 className="font-display text-lg sm:text-xl font-bold text-white">
                {isAr ? 'بوابة إدارة Drama Plus' : 'Drama Plus Admin Portal'}
              </h1>
              <p className="text-xs text-[#9E888C]">
                {isAr
                  ? 'المرحلة الأولى — تحقق الجلسة والصلاحيات (قراءة فقط)'
                  : 'Phase 1 — Read-Only Session & Access Verification'}
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onBackToSite}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-[#190D13] hover:bg-[#25121B] border border-[#351724] text-xs font-medium text-[#D4C5C7] hover:text-white transition-colors cursor-pointer shrink-0"
          >
            <BackIcon className="w-3.5 h-3.5" />
            <span>{isAr ? 'العودة للموقع' : 'Back to Site'}</span>
          </button>
        </div>

        {/* State: checking or authenticated (waiting on server verification) */}
        {(session.status === 'checking' ||
          session.status === 'authenticated') && (
          <div className="py-8 flex flex-col items-center text-center space-y-4">
            <Loader2 className="w-9 h-9 text-[#E11D38] animate-spin" />
            <div className="space-y-1.5">
              <p className="text-base font-semibold text-white">
                {session.status === 'checking'
                  ? isAr
                    ? 'جاري فحص الجلسة...'
                    : 'Checking session...'
                  : isAr
                    ? 'تمت المصادقة — جاري التحقق من صلاحيات الإدارة من الخادم...'
                    : 'Authenticated — verifying admin permissions from server...'}
              </p>
              <p className="text-xs text-[#9E888C] max-w-sm">
                {isAr
                  ? 'لا يتم منح الوصول إلى لوحة الإدارة إلا بعد اكتمال التحقق المباشر من خادم Firestore.'
                  : 'Admin access remains closed until live server verification completes.'}
              </p>
            </div>
          </div>
        )}

        {/* State: unauthenticated (visitor) — Google Sign-In + Email/Password (no account registration) */}
        {session.status === 'unauthenticated' && (
          <div className="space-y-5">
            <p className="text-sm text-[#C9B9BC] leading-relaxed">
              {isAr
                ? 'سجّل الدخول بحساب إداري قائم ومفعّل مسبقاً. نجاح المصادقة لا يمنح الصلاحية تلقائياً قبل اكتمال التحقق من خادم Firestore.'
                : 'Sign in with an existing, pre-authorized administrator account. Authentication alone does not grant access until live Firestore verification completes.'}
            </p>

            {/* Primary Option: Google Sign-In (select_account via popup) */}
            <button
              type="button"
              disabled={signInBusy}
              onClick={() => void signInWithGoogle()}
              className="w-full py-3 px-4 rounded-xl bg-white hover:bg-[#F3F4F6] disabled:opacity-60 text-[#111827] text-sm font-bold flex items-center justify-center gap-2.5 transition-colors cursor-pointer shadow-sm"
            >
              {signInMethodBusy === 'google' ? (
                <Loader2 className="w-4 h-4 animate-spin text-[#111827]" />
              ) : (
                <svg
                  aria-hidden="true"
                  className="w-4 h-4 shrink-0"
                  viewBox="0 0 24 24"
                >
                  <path
                    fill="#4285F4"
                    d="M23.49 12.27c0-.79-.07-1.54-.2-2.27H12v4.3h6.44a5.5 5.5 0 0 1-2.39 3.61v3h3.87c2.26-2.08 3.57-5.15 3.57-8.64Z"
                  />
                  <path
                    fill="#34A853"
                    d="M12 24c3.24 0 5.95-1.07 7.93-2.91l-3.87-3c-1.07.72-2.45 1.15-4.06 1.15-3.12 0-5.77-2.11-6.71-4.95H1.29v3.1A12 12 0 0 0 12 24Z"
                  />
                  <path
                    fill="#FBBC05"
                    d="M5.29 14.29A7.22 7.22 0 0 1 4.91 12c0-.79.14-1.56.38-2.29v-3.1H1.29A12 12 0 0 0 0 12c0 1.94.46 3.77 1.29 5.39l4-3.1Z"
                  />
                  <path
                    fill="#EA4335"
                    d="M12 4.76c1.76 0 3.34.61 4.58 1.8l3.44-3.44C17.95 1.19 15.24 0 12 0A12 12 0 0 0 1.29 6.61l4 3.1C6.23 6.87 8.88 4.76 12 4.76Z"
                  />
                </svg>
              )}
              <span>
                {signInMethodBusy === 'google'
                  ? isAr
                    ? 'جاري تسجيل الدخول عبر Google...'
                    : 'Signing in with Google...'
                  : isAr
                    ? 'تسجيل الدخول بحساب Google'
                    : 'Sign in with Google'}
              </span>
            </button>

            <div className="flex items-center gap-3 text-xs text-[#7E6A70]">
              <span className="h-px flex-1 bg-[#2A111B]" />
              <span>
                {isAr
                  ? 'أو بالبريد الإلكتروني وكلمة المرور'
                  : 'or with Email & Password'}
              </span>
              <span className="h-px flex-1 bg-[#2A111B]" />
            </div>

            {signInError && (
              <div
                role="alert"
                className="rounded-xl bg-[#2A0B14] border border-[#6E1A2D] px-3.5 py-2.5 space-y-1"
              >
                <p className="text-xs text-[#FCA5A5]">
                  {formatSignInError(signInError, isAr)}
                </p>
                <p dir="ltr" className="text-[11px] font-mono text-[#D69EA8]">
                  Code: {signInError}
                </p>
              </div>
            )}

            <form onSubmit={handleSubmit} className="space-y-4">
              <div className="space-y-1.5">
                <label
                  htmlFor="admin-email"
                  className="block text-xs font-semibold text-[#D4C5C7]"
                >
                  {isAr ? 'البريد الإلكتروني' : 'Email Address'}
                </label>
                <input
                  id="admin-email"
                  type="email"
                  dir="ltr"
                  autoComplete="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="admin@dramaplusapp.com"
                  className="w-full rounded-xl bg-[#0A0507] border border-[#341622] focus:border-[#E11D38] focus:outline-none px-3.5 py-2.5 text-sm text-white placeholder:text-[#6B5A5F]"
                />
              </div>

              <div className="space-y-1.5">
                <label
                  htmlFor="admin-password"
                  className="block text-xs font-semibold text-[#D4C5C7]"
                >
                  {isAr ? 'كلمة المرور' : 'Password'}
                </label>
                <input
                  id="admin-password"
                  type="password"
                  dir="ltr"
                  autoComplete="current-password"
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="w-full rounded-xl bg-[#0A0507] border border-[#341622] focus:border-[#E11D38] focus:outline-none px-3.5 py-2.5 text-sm text-white"
                />
              </div>

              <button
                type="submit"
                disabled={signInBusy}
                className="w-full py-3 px-4 rounded-xl bg-gradient-to-b from-[#F42A4B] to-[#D41736] hover:from-[#FF3858] hover:to-[#E11D38] disabled:opacity-60 text-white text-sm font-bold flex items-center justify-center gap-2 transition-colors cursor-pointer"
              >
                {signInMethodBusy === 'email' ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <Lock className="w-4 h-4" />
                )}
                <span>
                  {signInMethodBusy === 'email'
                    ? isAr
                      ? 'جاري تسجيل الدخول...'
                      : 'Signing in...'
                    : isAr
                      ? 'تسجيل الدخول والتحقق'
                      : 'Sign In & Verify'}
                </span>
              </button>
            </form>
          </div>
        )}

        {/* State: denied */}
        {session.status === 'denied' && (
          <div className="space-y-5">
            <div
              role="alert"
              className="rounded-2xl bg-[#260912] border border-[#68192C] p-4 space-y-2"
            >
              <h2 className="text-sm font-bold text-[#FCA5A5]">
                {isAr ? 'تم رفض الوصول إلى لوحة الإدارة' : 'Admin Access Denied'}
              </h2>
              <p className="text-sm text-[#E5D4D7] leading-relaxed">
                {session.denialReason
                  ? DENIAL_MESSAGES[session.denialReason][lang]
                  : isAr
                    ? 'لا يملك هذا الحساب صلاحية دخول لوحة الإدارة.'
                    : 'This account does not have permission to access the admin portal.'}
              </p>
              {session.authUser?.email && (
                <p className="text-xs text-[#9E888C] pt-1 font-mono" dir="ltr">
                  {session.authUser.email}
                </p>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={() => void logout()}
                className="flex-1 py-2.5 px-4 rounded-xl bg-[#240B14] hover:bg-[#35101D] border border-[#56192A] text-white text-sm font-semibold inline-flex items-center justify-center gap-2 cursor-pointer"
              >
                <LogOut className="w-4 h-4" />
                <span>{isAr ? 'تسجيل الخروج' : 'Sign Out'}</span>
              </button>
            </div>
          </div>
        )}

        {/* State: verificationError (Fail Closed) */}
        {session.status === 'verificationError' && (
          <div className="space-y-5">
            <div
              role="alert"
              className="rounded-2xl bg-[#241309] border border-[#6E3A14] p-4 space-y-2"
            >
              <h2 className="text-sm font-bold text-[#FCD34D]">
                {isAr
                  ? 'تعذّر إتمام التحقق — تم منع الدخول مؤقتاً (Fail Closed)'
                  : 'Verification Failed — Access Temporarily Blocked (Fail Closed)'}
              </h2>
              <p className="text-sm text-[#EADFD8] leading-relaxed">
                {session.errorCode
                  ? ERROR_MESSAGES[session.errorCode][lang]
                  : ERROR_MESSAGES.UNKNOWN_ERROR[lang]}
              </p>
              {session.errorCode && (
                <p
                  dir="ltr"
                  className="text-[11px] font-mono text-[#D6B99E] pt-1"
                >
                  Code: {session.errorCode}
                </p>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-3">
              {(session.authUser ||
                session.errorCode !== 'FIREBASE_NOT_CONFIGURED') && (
                <button
                  type="button"
                  onClick={() => void revalidate()}
                  className="flex-1 py-2.5 px-4 rounded-xl bg-[#240B14] hover:bg-[#35101D] border border-[#56192A] text-white text-sm font-semibold inline-flex items-center justify-center gap-2 cursor-pointer"
                >
                  <RefreshCw className="w-4 h-4" />
                  <span>{isAr ? 'إعادة التحقق' : 'Retry Verification'}</span>
                </button>
              )}

              {session.authUser && (
                <button
                  type="button"
                  onClick={() => void logout()}
                  className="py-2.5 px-4 rounded-xl bg-[#181014] hover:bg-[#24161D] border border-[#351F2A] text-[#D4C5C7] hover:text-white text-sm font-semibold inline-flex items-center justify-center gap-2 cursor-pointer"
                >
                  <LogOut className="w-4 h-4" />
                  <span>{isAr ? 'تسجيل الخروج' : 'Sign Out'}</span>
                </button>
              )}
            </div>
          </div>
        )}
      </div>
    </section>
  );
};
