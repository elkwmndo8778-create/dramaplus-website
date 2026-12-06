import React from 'react';
import { Language, PageRoute } from '../types/drama';
import { UI_TEXT } from '../data/translations';

interface PartnershipsPageProps {
  lang: Language;
  onNavigate: (route: PageRoute) => void;
}

export const PartnershipsPage: React.FC<PartnershipsPageProps> = ({
  lang,
  onNavigate,
}) => {
  const t = UI_TEXT[lang].partnerships;

  return (
    <div className="max-w-[1280px] mx-auto px-4 sm:px-8 py-12 space-y-16">
      {/* Page Hero Header */}
      <header className="space-y-4 border-b border-[#261015] pb-8 max-w-3xl">
        <div className="text-xs font-medium text-[#D97706]">{t.kicker}</div>
        <h1 className="font-display text-3xl sm:text-5xl font-bold text-white leading-tight">
          {t.title}
        </h1>
        <p className="text-base text-[#D4C5C7] leading-relaxed">{t.subtitle}</p>
      </header>

      {/* Commercial Distribution Frameworks (Asymmetric Bento Grid) */}
      <section className="space-y-6">
        <h2 className="font-display text-2xl font-bold text-white">
          {t.modelsTitle}
        </h2>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
          {/* Marquee Model 1: Exclusive Territorial Licensing (col-span-7) */}
          <div className="lg:col-span-7 p-7 rounded-lg bg-[#120609] border border-[#2F131A] flex flex-col justify-between space-y-6">
            <div className="space-y-3">
              <h3 className="font-display text-xl font-bold text-white">
                {t.model1Title}
              </h3>
              <p className="text-sm sm:text-base text-[#D4C5C7] leading-relaxed">
                {t.model1Body}
              </p>
            </div>
            <div className="pt-4 border-t border-[#240F14] text-xs text-[#F59E0B]">
              {t.model1Meta}
            </div>
          </div>

          {/* Model 2: Non-Exclusive Revenue Sharing (col-span-5) */}
          <div className="lg:col-span-5 p-7 rounded-lg bg-[#100609] border border-[#281117] flex flex-col justify-between space-y-6">
            <div className="space-y-3">
              <h3 className="font-display text-xl font-bold text-white">
                {t.model2Title}
              </h3>
              <p className="text-sm text-[#D4C5C7] leading-relaxed">
                {t.model2Body}
              </p>
            </div>
            <div className="pt-4 border-t border-[#240F14] text-xs text-[#D97706]">
              {t.model2Meta}
            </div>
          </div>

          {/* Model 3: Co-Development & Format Localization (Full 12-col span) */}
          <div className="lg:col-span-12 p-7 rounded-lg bg-[#100609] border border-[#281117] flex flex-col md:flex-row md:items-center justify-between gap-6">
            <div className="space-y-2 max-w-3xl">
              <h3 className="font-display text-xl font-bold text-white">
                {t.model3Title}
              </h3>
              <p className="text-sm text-[#D4C5C7] leading-relaxed">
                {t.model3Body}
              </p>
            </div>
            <div className="text-xs text-[#9E888C] md:text-end shrink-0">
              {t.model3Meta}
            </div>
          </div>
        </div>
      </section>

      {/* Acquisition & Onboarding Workflow */}
      <section className="space-y-6 pt-4 border-t border-[#220E13]">
        <h2 className="font-display text-2xl font-bold text-white">
          {t.workflowTitle}
        </h2>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
          <div className="p-6 rounded-lg bg-[#0E0507] border border-[#240F14] space-y-3">
            <h3 className="font-display text-base font-semibold text-white">
              {t.step1Title}
            </h3>
            <p className="text-sm text-[#B8A6A9] leading-relaxed">
              {t.step1Body}
            </p>
          </div>

          <div className="p-6 rounded-lg bg-[#0E0507] border border-[#240F14] space-y-3">
            <h3 className="font-display text-base font-semibold text-white">
              {t.step2Title}
            </h3>
            <p className="text-sm text-[#B8A6A9] leading-relaxed">
              {t.step2Body}
            </p>
          </div>

          <div className="p-6 rounded-lg bg-[#0E0507] border border-[#240F14] space-y-3">
            <h3 className="font-display text-base font-semibold text-white">
              {t.step3Title}
            </h3>
            <p className="text-sm text-[#B8A6A9] leading-relaxed">
              {t.step3Body}
            </p>
          </div>
        </div>
      </section>

      {/* Technical & Editorial Delivery Standards */}
      <section className="p-7 rounded-lg bg-[#100609] border border-[#281117] space-y-5">
        <h2 className="font-display text-xl font-bold text-white">
          {t.specsTitle}
        </h2>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-sm text-[#D4C5C7]">
          <div className="p-4 rounded bg-[#080405] border border-[#220E13]">
            {t.specFormat}
          </div>
          <div className="p-4 rounded bg-[#080405] border border-[#220E13]">
            {t.specEpisodeLength}
          </div>
          <div className="p-4 rounded bg-[#080405] border border-[#220E13]">
            {t.specSeriesArc}
          </div>
          <div className="p-4 rounded bg-[#080405] border border-[#220E13]">
            {t.specRights}
          </div>
        </div>
      </section>

      {/* Direct Acquisitions Desk Conversion Block */}
      <section className="p-8 sm:p-10 rounded-lg bg-gradient-to-br from-[#20080E] via-[#130609] to-[#080405] border border-[#3E1620] flex flex-col md:flex-row items-start md:items-center justify-between gap-6">
        <div className="space-y-2 max-w-2xl">
          <h2 className="font-display text-2xl font-bold text-white">
            {t.ctaTitle}
          </h2>
          <p className="text-sm text-[#D4C5C7] leading-relaxed">{t.ctaBody}</p>
        </div>

        <div className="flex flex-wrap items-center gap-3 shrink-0">
          <button
            type="button"
            onClick={() => onNavigate('contact')}
            className="px-6 py-3 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-sm font-semibold transition-colors cursor-pointer whitespace-nowrap shrink-0"
          >
            {t.ctaButton}
          </button>
          <a
            href="mailto:licensing@dramaplusapp.com"
            className="px-5 py-3 rounded-md bg-[#16080C] hover:bg-[#240E14] border border-[#3A161E] text-xs font-mono-tabular text-[#F59E0B] transition-colors whitespace-nowrap shrink-0"
          >
            licensing@dramaplusapp.com
          </a>
        </div>
      </section>
    </div>
  );
};
