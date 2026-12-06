import React from 'react';
import { Language, PageRoute } from '../types/drama';
import { UI_TEXT } from '../data/translations';
import { MobileReferencePreviewCard } from '../components/MobileHeaderFooterPreviewModal';

interface AboutPageProps {
  lang: Language;
  onNavigate: (route: PageRoute, legalSection?: 'privacy' | 'terms') => void;
  onRequestAppDownload: () => void;
}

export const AboutPage: React.FC<AboutPageProps> = ({
  lang,
  onNavigate,
  onRequestAppDownload,
}) => {
  const t = UI_TEXT[lang].about;

  return (
    <div className="max-w-[1280px] mx-auto px-4 sm:px-8 py-12 space-y-16">
      {/* Header */}
      <header className="space-y-4 border-b border-[#261015] pb-8 max-w-3xl">
        <div className="text-xs font-medium text-[#D97706]">{t.kicker}</div>
        <h1 className="font-display text-3xl sm:text-5xl font-bold text-white leading-tight">
          {t.title}
        </h1>
        <p className="text-base text-[#D4C5C7] leading-relaxed">{t.subtitle}</p>
      </header>

      {/* Two-Column Narrative: Why Short-Form Drama & Kuwait City Hub */}
      <section className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-stretch">
        <div className="lg:col-span-6 p-7 rounded-lg bg-[#110609] border border-[#281117] space-y-4">
          <h2 className="font-display text-2xl font-bold text-white">
            {t.missionTitle}
          </h2>
          <p className="text-sm sm:text-base text-[#D4C5C7] leading-relaxed">
            {t.missionBody}
          </p>
        </div>

        <div className="lg:col-span-6 p-7 rounded-lg bg-[#110609] border border-[#281117] space-y-4">
          <h2 className="font-display text-2xl font-bold text-white">
            {t.kuwaitHubTitle}
          </h2>
          <p className="text-sm sm:text-base text-[#D4C5C7] leading-relaxed">
            {t.kuwaitHubBody}
          </p>
        </div>
      </section>

      {/* Platform Principles */}
      <section className="space-y-6 pt-4 border-t border-[#220E13]">
        <h2 className="font-display text-2xl font-bold text-white">
          {t.standardsTitle}
        </h2>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
          <div className="p-6 rounded-lg bg-[#0E0507] border border-[#240F14] space-y-3">
            <h3 className="font-display text-base font-semibold text-white">
              {t.standard1Title}
            </h3>
            <p className="text-sm text-[#B8A6A9] leading-relaxed">
              {t.standard1Body}
            </p>
          </div>

          <div className="p-6 rounded-lg bg-[#0E0507] border border-[#240F14] space-y-3">
            <h3 className="font-display text-base font-semibold text-white">
              {t.standard2Title}
            </h3>
            <p className="text-sm text-[#B8A6A9] leading-relaxed">
              {t.standard2Body}
            </p>
          </div>

          <div className="p-6 rounded-lg bg-[#0E0507] border border-[#240F14] space-y-3">
            <h3 className="font-display text-base font-semibold text-white">
              {t.standard3Title}
            </h3>
            <p className="text-sm text-[#B8A6A9] leading-relaxed">
              {t.standard3Body}
            </p>
          </div>
        </div>
      </section>

      {/* Mobile Header & Footer Full Reference Preview Section */}
      <section className="p-6 sm:p-10 rounded-xl bg-[#0D0508] border border-[#2C1119] space-y-6">
        <div className="text-center space-y-2 max-w-2xl mx-auto">
          <h2 className="font-display text-2xl font-bold text-white">
            معاينة كاملة للهيدر والفوتر على شاشة الهاتف
          </h2>
          <p className="text-sm text-[#A1A6B4]">
            محاكاة مباشرة بعرض شاشة الهاتف لإظهار تطابق الهيدر والشعار والتاج الأحمر وعبارة «دراما قصيرة استثنائية» وتفاصيل الفوتر حرفياً مع الصورة المرجعية.
          </p>
        </div>

        <MobileReferencePreviewCard
          onNavigate={onNavigate}
          onRequestAppDownload={onRequestAppDownload}
        />
      </section>

      {/* Corporate Directory Facts */}
      <section className="p-8 rounded-lg bg-[#100609] border border-[#2A1117] space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-[#220E13] pb-4">
          <h2 className="font-display text-xl font-bold text-white">
            {t.corporateFactsTitle}
          </h2>
          <button
            type="button"
            onClick={() => onNavigate('partnerships')}
            className="text-xs font-semibold text-[#F59E0B] hover:underline self-start sm:self-center cursor-pointer"
          >
            {lang === 'en'
              ? 'View Licensing & Revenue-Sharing Models →'
              : 'استعرض نماذج الترخيص وتقاسم الإيرادات ←'}
          </button>
        </div>

        <dl className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6 text-sm">
          <div>
            <dt className="text-xs text-[#8F7A7E] mb-1">اسم المنصة</dt>
            <dd className="font-semibold text-white">Drama Plus</dd>
          </div>
          <div>
            <dt className="text-xs text-[#8F7A7E] mb-1">{t.hqLabel}</dt>
            <dd className="font-medium text-white">مدينة الكويت، الكويت</dd>
          </div>
          <div>
            <dt className="text-xs text-[#8F7A7E] mb-1">{t.domainLabel}</dt>
            <dd
              dir="ltr"
              className="font-mono-tabular font-medium text-[#F87171] text-right"
            >
              https://dramaplusapp.com
            </dd>
          </div>
          <div>
            <dt className="text-xs text-[#8F7A7E] mb-1">
              الدعم الفني والاستفسارات
            </dt>
            <dd className="font-mono-tabular font-medium text-[#F87171]">
              <a
                href="mailto:support@dramaplusapp.com"
                dir="ltr"
                className="hover:underline"
              >
                support@dramaplusapp.com
              </a>
            </dd>
          </div>
        </dl>
      </section>
    </div>
  );
};
