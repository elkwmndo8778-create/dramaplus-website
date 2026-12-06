import React from 'react';
import { Language, PageRoute } from '../types/drama';
import { UI_TEXT } from '../data/translations';
import { BrandLogo } from './BrandLogo';

interface FooterProps {
  lang: Language;
  onNavigate: (route: PageRoute, legalSection?: 'privacy' | 'terms') => void;
  onToggleLanguage: () => void;
  onRequestAppDownload: () => void;
}

export const Footer: React.FC<FooterProps> = ({
  lang,
  onNavigate,
  onRequestAppDownload,
}) => {
  const t = UI_TEXT[lang].footer;
  const isAr = lang === 'ar';

  return (
    <footer
      dir={isAr ? 'rtl' : 'ltr'}
      className="relative w-full max-w-full bg-[#070507] border-t border-[#240D14] text-[#9CA3AF] mt-20 overflow-hidden"
    >
      {/* Subtle top red ambient glow */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-0 top-0 h-28 bg-gradient-to-b from-[#3A0B17]/20 to-transparent"
      />

      <div
        className={`relative max-w-[1140px] mx-auto px-4 sm:px-8 py-12 sm:py-16 space-y-10 ${
          isAr ? 'text-right' : 'text-left'
        }`}
      >
        {/* 1. Brand Logo + https://dramaplusapp.com + Platform Description + Support Email */}
        <div className="space-y-6 max-w-2xl">
          <div>
            <button
              type="button"
              onClick={() => onNavigate('home')}
              aria-label="Drama Plus — https://dramaplusapp.com"
              className="inline-flex items-center cursor-pointer focus-visible:outline-2 focus-visible:outline-[#E11D38] rounded-xl max-w-full"
            >
              <BrandLogo lang={lang} variant="footer" />
            </button>
          </div>

          <p className="text-base sm:text-lg text-[#A1A6B4] leading-[1.85] font-normal">
            {t.description}
          </p>

          <div className="flex flex-wrap items-center gap-2 text-base sm:text-lg pt-1">
            <span className="text-[#9CA3AF]">{t.supportLabel}</span>
            <a
              href="mailto:support@dramaplusapp.com"
              dir="ltr"
              className="font-medium text-[#F87171] hover:text-[#FCA5A5] underline underline-offset-4 transition-colors break-all sm:break-normal"
            >
              support@dramaplusapp.com
            </a>
          </div>
        </div>

        {/* 2. Quick Links (روابط سريعة / Quick Links) */}
        <div className="space-y-4 pt-2">
          <h3 className="font-display text-lg sm:text-xl font-bold text-white">
            {t.quickLinksTitle}
          </h3>
          <ul className="space-y-3.5 text-base sm:text-lg text-[#9CA3AF]">
            <li>
              <button
                type="button"
                onClick={() => onNavigate('home')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                {t.homeLink}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('discover')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                {t.discoverLink}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('about')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                {t.appFeaturesLink}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('partnerships')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                {t.partnersLink}
              </button>
            </li>
          </ul>
        </div>

        {/* 3. Legal & Compliance (القوانين والامتثال / Legal & Compliance) */}
        <div className="space-y-4 pt-2">
          <h3 className="font-display text-lg sm:text-xl font-bold text-white">
            {t.legalTitle}
          </h3>
          <ul className="space-y-3.5 text-base sm:text-lg text-[#9CA3AF]">
            <li>
              <button
                type="button"
                onClick={() => onNavigate('legal', 'privacy')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                {t.privacyPolicy}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('legal', 'terms')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                {t.termsOfService}
              </button>
            </li>
            <li>
              {/* Trigger button (not an external link before APK/store release) */}
              <button
                type="button"
                onClick={onRequestAppDownload}
                aria-haspopup="dialog"
                className="text-[#F87171] hover:text-white transition-colors cursor-pointer font-medium"
              >
                {t.downloadOfficialApp}
              </button>
            </li>
          </ul>
        </div>

        {/* 4. Company Details & Explicit Demo Content Notice */}
        <div className="pt-8 border-t border-[#1D0D13] space-y-3 text-sm sm:text-base text-[#9CA3AF]">
          <div className="flex flex-wrap items-center gap-x-6 gap-y-2">
            <div>
              <span className="text-[#7E8494]">{t.platformNameLabel} </span>
              <span className="text-white font-semibold">Drama Plus</span>
            </div>
            <div>
              <span className="text-[#7E8494]">{t.headquartersLabel} </span>
              <span className="text-white font-medium">
                {t.headquartersValue}
              </span>
            </div>
            <div>
              <span className="text-[#7E8494]">{t.websiteLabel} </span>
              <a
                href="https://dramaplusapp.com"
                dir="ltr"
                className="font-mono-tabular text-[#F87171] hover:underline break-all sm:break-normal"
              >
                https://dramaplusapp.com
              </a>
            </div>
          </div>
          <p className="text-xs text-[#9E888C] leading-relaxed pt-2 max-w-3xl">
            {t.demoDisclaimer}
          </p>
          <p className="text-xs text-[#6B7280] pt-1">{t.copyright}</p>
        </div>
      </div>
    </footer>
  );
};
