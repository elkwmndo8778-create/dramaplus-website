import React from 'react';
import {
  ArrowLeft,
  ArrowRight,
  Crown,
  LogOut,
  RefreshCw,
  ShieldCheck,
} from 'lucide-react';
import { AdminAccessGate } from '../components/AdminAccessGate';
import { AdminSeriesCatalogSection } from '../components/AdminSeriesCatalogSection';
import { AdminContentManagementSection } from '../components/AdminContentManagementSection';
import { AdminAccessLevel, VerifiedAdminProfile } from '../types/adminAuth';
import { Language } from '../types/drama';

interface AdminPortalPageProps {
  lang: Language;
  onBackToSite: () => void;
}

const ACCESS_LEVEL_LABELS: Record<
  AdminAccessLevel,
  { ar: string; en: string }
> = {
  primary_owner: {
    ar: 'المالك الأساسي (Primary Owner)',
    en: 'Primary Owner',
  },
  secondary_owner: {
    ar: 'المالك الثانوي (Secondary Owner)',
    en: 'Secondary Owner',
  },
  admin: {
    ar: 'أدمن نشط (Admin)',
    en: 'Active Admin',
  },
};

const VerifiedAdminStatusShell: React.FC<{
  lang: Language;
  profile: VerifiedAdminProfile;
  onRevalidate: () => Promise<void>;
  onLogout: () => Promise<void>;
  onBackToSite: () => void;
}> = ({ lang, profile, onRevalidate, onLogout, onBackToSite }) => {
  const isAr = lang === 'ar';
  const BackIcon = isAr ? ArrowRight : ArrowLeft;

  return (
    <section
      dir={isAr ? 'rtl' : 'ltr'}
      className="max-w-[920px] mx-auto px-4 sm:px-6 py-10 sm:py-14 space-y-6"
    >
      <div className="rounded-3xl bg-[#11060B] border border-[#2F121D] p-6 sm:p-8 shadow-[0_24px_64px_rgba(0,0,0,0.6)] space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-[#251018] pb-5">
          <div className="flex items-center gap-3.5">
            <div className="w-12 h-12 rounded-2xl bg-[#240B14] border border-[#56192B] flex items-center justify-center text-[#F87171]">
              {profile.isOwner ? (
                <Crown className="w-6 h-6" />
              ) : (
                <ShieldCheck className="w-6 h-6" />
              )}
            </div>
            <div>
              <h1 className="font-display text-xl sm:text-2xl font-bold text-white">
                {isAr
                  ? 'تم التحقق من جلسة الإدارة بنجاح'
                  : 'Admin Session Verified'}
              </h1>
              <p className="text-xs sm:text-sm text-[#A9959A]">
                {ACCESS_LEVEL_LABELS[profile.accessLevel][lang]}
              </p>
              <p className="text-[11px] text-[#8F7A7E] mt-0.5">
                {isAr
                  ? 'التحقق الإداري + إدارة المحتوى'
                  : 'Verified Admin Access + Content Management'}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              onClick={() => void onRevalidate()}
              className="px-3.5 py-2 rounded-xl bg-[#1D0D14] hover:bg-[#2C131E] border border-[#421A2A] text-xs font-semibold text-white inline-flex items-center gap-1.5 cursor-pointer"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              <span>{isAr ? 'إعادة التحقق' : 'Revalidate'}</span>
            </button>

            <button
              type="button"
              onClick={() => void onLogout()}
              className="px-3.5 py-2 rounded-xl bg-[#2A0B14] hover:bg-[#3B101D] border border-[#611A2E] text-xs font-semibold text-[#FCA5A5] inline-flex items-center gap-1.5 cursor-pointer"
            >
              <LogOut className="w-3.5 h-3.5" />
              <span>{isAr ? 'تسجيل الخروج' : 'Sign Out'}</span>
            </button>

            <button
              type="button"
              onClick={onBackToSite}
              className="px-3.5 py-2 rounded-xl bg-[#161218] hover:bg-[#221B24] border border-[#302733] text-xs font-semibold text-[#D4C5C7] hover:text-white inline-flex items-center gap-1.5 cursor-pointer"
            >
              <BackIcon className="w-3.5 h-3.5" />
              <span>{isAr ? 'الموقع العام' : 'Public Site'}</span>
            </button>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div className="rounded-2xl bg-[#0B0508] border border-[#241017] p-4 space-y-1">
            <div className="text-xs text-[#8F7A7E]">
              {isAr ? 'مستوى الصلاحية المعتمد' : 'Verified Access Level'}
            </div>
            <div className="text-sm font-bold text-white">
              {ACCESS_LEVEL_LABELS[profile.accessLevel][lang]}
            </div>
          </div>

          <div className="rounded-2xl bg-[#0B0508] border border-[#241017] p-4 space-y-1">
            <div className="text-xs text-[#8F7A7E]">
              {isAr ? 'البريد الإلكتروني' : 'Authenticated Email'}
            </div>
            <div dir="ltr" className="text-sm font-mono text-[#E5D4D7] break-all">
              {profile.email ?? '—'}
            </div>
          </div>

          <div className="rounded-2xl bg-[#0B0508] border border-[#241017] p-4 space-y-1">
            <div className="text-xs text-[#8F7A7E]">
              {isAr ? 'معرّف الحساب (UID)' : 'Account UID'}
            </div>
            <div dir="ltr" className="text-xs font-mono text-[#C9B9BC] break-all">
              {profile.uid}
            </div>
          </div>

          <div className="rounded-2xl bg-[#0B0508] border border-[#241017] p-4 space-y-1">
            <div className="text-xs text-[#8F7A7E]">
              {isAr ? 'فحص وثيقة حماية المالك (owner_guard)' : 'Owner Guard Verification'}
            </div>
            <div className="text-sm font-semibold text-white">
              {profile.ownerGuardChecked
                ? isAr
                  ? 'تم التحقق من الخادم بنجاح'
                  : 'Verified from server'
                : isAr
                  ? 'غير مطلوب لحساب admin القياسي'
                  : 'Not required for standard admin'}
            </div>
          </div>
        </div>

        <div className="rounded-2xl bg-[#160910] border border-[#341623] p-4 text-xs sm:text-sm text-[#D4C5C7] leading-relaxed">
          {isAr
            ? 'تتيح لوحة الإدارة للمستخدم الإداري المتحقق إضافة وتعديل المسلسلات والحلقات. تظل أزرار النشر وسحب النشر معطلة لحين التحقق من توافق قواعد Firestore المنشورة مع دورة النشر. وثائق الحقوق لا تظهر إلا للمالك الأساسي. لا يتم تخزين الصلاحيات الإدارية في localStorage أو sessionStorage.'
            : 'Verified admins can create and edit series and episodes. Publishing and unpublishing controls remain disabled until the deployed Firestore rules are verified against the publication lifecycle. Rights documents are shown only to the Primary Owner. Admin privileges are never stored in localStorage or sessionStorage.'}
        </div>
      </div>

      <AdminContentManagementSection lang={lang} profile={profile} />
      <AdminSeriesCatalogSection lang={lang} profile={profile} />
    </section>
  );
};

export default function AdminPortalPage({
  lang,
  onBackToSite,
}: AdminPortalPageProps) {
  return (
    <AdminAccessGate lang={lang} onBackToSite={onBackToSite}>
      {({ profile, onRevalidate, onLogout }) => (
        <VerifiedAdminStatusShell
          lang={lang}
          profile={profile}
          onRevalidate={onRevalidate}
          onLogout={onLogout}
          onBackToSite={onBackToSite}
        />
      )}
    </AdminAccessGate>
  );
}
