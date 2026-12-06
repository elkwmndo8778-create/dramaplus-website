import React from 'react';
import { Download, Menu, X, Smartphone } from 'lucide-react';
import { Language, PageRoute } from '../types/drama';
import { UI_TEXT } from '../data/translations';
import { BrandLogo, RedCrownIcon } from './BrandLogo';

interface AppComingSoonModalProps {
  lang: Language;
  isOpen: boolean;
  onClose: () => void;
}

export const AppComingSoonModal: React.FC<AppComingSoonModalProps> = ({
  lang,
  isOpen,
  onClose,
}) => {
  if (!isOpen) return null;

  const t = UI_TEXT[lang].modal;
  const isAr = lang === 'ar';

  return (
    <div
      dir={isAr ? 'rtl' : 'ltr'}
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 backdrop-blur-xs p-4"
      onClick={onClose}
    >
      <div
        className={`w-full max-w-md rounded-2xl bg-[#0D060A] border border-[#3B1522] p-6 sm:p-7 ${
          isAr ? 'text-right' : 'text-left'
        } space-y-5 shadow-[0_0_40px_rgba(225,29,56,0.28)]`}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-[#251017] pb-4">
          <BrandLogo lang={lang} variant="header" />
          <button
            type="button"
            onClick={onClose}
            aria-label={t.closeLabel}
            className="w-9 h-9 rounded-xl bg-[#181218] border border-[#2F2028] text-[#C8CBD4] hover:text-white flex items-center justify-center cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="space-y-3">
          <div className="inline-flex items-center gap-2 text-sm font-bold text-[#F87171]">
            <Smartphone className="w-4 h-4" />
            <span>{t.comingSoonTitle}</span>
          </div>
          <p className="text-base text-[#D1D5DB] leading-relaxed">
            {t.comingSoonBody}{' '}
            <span dir="ltr" className="font-mono-tabular text-[#F87171]">
              https://dramaplusapp.com
            </span>
            .
          </p>
          <p className="text-sm text-[#9CA3AF]">
            {t.supportPrefix}{' '}
            <a
              href="mailto:support@dramaplusapp.com"
              dir="ltr"
              className="text-[#F87171] underline"
            >
              support@dramaplusapp.com
            </a>
          </p>
        </div>

        <div className="pt-2">
          <button
            type="button"
            onClick={onClose}
            className="w-full py-3 rounded-xl bg-gradient-to-b from-[#F42A4B] to-[#D41736] hover:from-[#FF3858] hover:to-[#E11D38] text-white font-bold text-sm transition-colors cursor-pointer"
          >
            {t.continueBrowsing}
          </button>
        </div>
      </div>
    </div>
  );
};

interface MobileReferencePreviewCardProps {
  lang: Language;
  onNavigate: (route: PageRoute, legalSection?: 'privacy' | 'terms') => void;
  onRequestAppDownload: () => void;
}

/**
 * Exact 390px mobile frame rendering the Header and Footer stacked together,
 * fully localized to the active language (AR RTL or EN LTR).
 */
export const MobileReferencePreviewCard: React.FC<
  MobileReferencePreviewCardProps
> = ({ lang, onNavigate, onRequestAppDownload }) => {
  const t = UI_TEXT[lang];
  const f = t.footer;
  const isAr = lang === 'ar';

  return (
    <div
      dir={isAr ? 'rtl' : 'ltr'}
      className="w-full max-w-[410px] mx-auto rounded-3xl overflow-hidden border border-[#34141F] bg-[#070507] shadow-[0_0_50px_rgba(225,29,56,0.2)]"
    >
      {/* Mobile Header Strip */}
      <div className="relative bg-[#0B0609] border-b border-[#2D1019] px-3.5 py-4 flex items-center justify-between gap-2">
        {/* Brand Lockup: 3D D Icon + Drama Plus with Red Crown + Localized Tagline */}
        <div className="flex items-center gap-2.5 shrink-0">
          <div className="w-12 h-12 rounded-2xl bg-[#13111C] p-1 border border-[#3F1624] shadow-[0_0_20px_rgba(225,29,56,0.35)] flex items-center justify-center shrink-0">
            <img
              src="/brand/drama-plus-icon.png"
              alt="Drama Plus"
              className="w-full h-full object-contain rounded-xl"
            />
          </div>

          <div className={`flex flex-col ${isAr ? 'items-end' : 'items-start'}`}>
            <div
              dir="ltr"
              className="relative inline-flex items-baseline gap-1 font-display font-extrabold tracking-tight leading-none pt-3"
            >
              <span className="text-white text-[21px]">Drama</span>
              <span className="relative inline-block text-[#E11D38] text-[21px]">
                <RedCrownIcon className="absolute -top-3.5 right-0 w-5 h-3.5 rotate-[8deg]" />
                Plus
              </span>
            </div>
            <span className="text-[11px] font-medium text-[#C8CBD4] mt-1 whitespace-nowrap">
              {t.brandTagline}
            </span>
          </div>
        </div>

        {/* Prominent Red Pill Button + Hamburger Box */}
        <div className="flex items-center gap-2 shrink-0">
          <button
            type="button"
            onClick={onRequestAppDownload}
            className="px-3.5 py-2 rounded-full bg-gradient-to-b from-[#F42A4B] to-[#D41736] text-white font-bold text-xs leading-tight shadow-[0_0_22px_rgba(244,42,75,0.5)] flex items-center gap-1.5 cursor-pointer"
          >
            <Download className="w-3.5 h-3.5 shrink-0" />
            <span className="text-center leading-tight">
              {t.nav.downloadAppNow}
            </span>
          </button>

          <div className="w-11 h-11 rounded-2xl bg-[#141318] border border-[#2C2A35] text-[#E5E7EB] flex items-center justify-center shrink-0">
            <Menu className="w-5 h-5" />
          </div>
        </div>
      </div>

      {/* Subtle Red Gradient Divider Strip */}
      <div className="h-5 bg-gradient-to-b from-[#2B0A13]/70 to-[#070507] border-b border-[#220B12]" />

      {/* Mobile Footer Body */}
      <div
        className={`px-6 py-9 space-y-8 ${
          isAr ? 'text-right' : 'text-left'
        } bg-[#070507]`}
      >
        {/* Footer Logo + https://dramaplusapp.com */}
        <div className="space-y-5">
          <div className="flex justify-start">
            <BrandLogo lang={lang} variant="footer" />
          </div>

          <p className="text-base text-[#A1A6B4] leading-[1.85]">
            {f.description}
          </p>

          <div className="flex flex-wrap items-center gap-2 text-base pt-1">
            <span className="text-[#9CA3AF]">{f.supportLabel}</span>
            <a
              href="mailto:support@dramaplusapp.com"
              dir="ltr"
              className="font-medium text-[#F87171] underline underline-offset-4"
            >
              support@dramaplusapp.com
            </a>
          </div>
        </div>

        {/* Quick Links */}
        <div className="space-y-3.5 pt-2">
          <h4 className="font-display text-lg font-bold text-white">
            {f.quickLinksTitle}
          </h4>
          <ul className="space-y-3 text-base text-[#9CA3AF]">
            <li>
              <button
                type="button"
                onClick={() => onNavigate('home')}
                className="hover:text-white cursor-pointer"
              >
                {f.homeLink}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('discover')}
                className="hover:text-white cursor-pointer"
              >
                {f.discoverLink}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('about')}
                className="hover:text-white cursor-pointer"
              >
                {f.appFeaturesLink}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('partnerships')}
                className="hover:text-white cursor-pointer"
              >
                {f.partnersLink}
              </button>
            </li>
          </ul>
        </div>

        {/* Legal & Compliance */}
        <div className="space-y-3.5 pt-2">
          <h4 className="font-display text-lg font-bold text-white">
            {f.legalTitle}
          </h4>
          <ul className="space-y-3 text-base text-[#9CA3AF]">
            <li>
              <button
                type="button"
                onClick={() => onNavigate('legal', 'privacy')}
                className="hover:text-white cursor-pointer"
              >
                {f.privacyPolicy}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('legal', 'terms')}
                className="hover:text-white cursor-pointer"
              >
                {f.termsOfService}
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={onRequestAppDownload}
                className="text-[#F87171] hover:text-white font-medium cursor-pointer"
              >
                {f.downloadOfficialApp}
              </button>
            </li>
          </ul>
        </div>

        {/* Company Details */}
        <div className="pt-5 border-t border-[#1D0D13] space-y-1.5 text-xs text-[#8E93A2]">
          <div>{f.platformNameLabel} Drama Plus</div>
          <div>
            {f.headquartersLabel} {f.headquartersValue}
          </div>
          <div
            dir="ltr"
            className={`${
              isAr ? 'text-right' : 'text-left'
            } font-mono-tabular text-[#F87171]`}
          >
            https://dramaplusapp.com
          </div>
        </div>
      </div>
    </div>
  );
};
