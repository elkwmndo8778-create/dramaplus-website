import React, { useState } from 'react';
import { Download, Menu, X, Smartphone, Globe } from 'lucide-react';
import { Language, PageRoute } from '../types/drama';
import { UI_TEXT } from '../data/translations';
import { BrandLogo } from './BrandLogo';

interface TopBarProps {
  lang: Language;
  currentRoute: PageRoute;
  onNavigate: (route: PageRoute, legalSection?: 'privacy' | 'terms') => void;
  onToggleLanguage: () => void;
  onRequestAppDownload: () => void;
  onOpenMobilePreview?: () => void;
}

export const TopBar: React.FC<TopBarProps> = ({
  lang,
  currentRoute,
  onNavigate,
  onToggleLanguage,
  onRequestAppDownload,
  onOpenMobilePreview,
}) => {
  const [drawerOpen, setDrawerOpen] = useState(false);
  const t = UI_TEXT[lang];
  const isAr = lang === 'ar';

  const handleNavClick = (
    route: PageRoute,
    legalSection?: 'privacy' | 'terms'
  ) => {
    onNavigate(route, legalSection);
    setDrawerOpen(false);
  };

  return (
    <>
      <header
        dir={isAr ? 'rtl' : 'ltr'}
        className="sticky top-0 z-40 w-full max-w-full overflow-hidden bg-[#090508]/95 backdrop-blur-md border-b border-[#2A1018] shadow-[0_6px_30px_rgba(180,18,45,0.12)]"
      >
        {/* Subtle Red Ambient Glow Bar at Top */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 h-full bg-gradient-to-l from-[#4A0D1A]/25 via-[#22070E]/15 to-transparent"
        />

        <div className="relative max-w-[1280px] mx-auto px-2.5 sm:px-6 h-18 sm:h-22 flex items-center justify-between gap-2 sm:gap-4">
          {/* Brand Zone: 3D 'D' Icon + Drama Plus Wordmark with Red Crown & Localized Tagline */}
          <button
            type="button"
            onClick={() => handleNavClick('home')}
            aria-label={`${t.brandName} — ${t.brandTagline}`}
            className="flex items-center cursor-pointer group focus-visible:outline-2 focus-visible:outline-[#E11D38] rounded-xl shrink-0 min-w-0"
          >
            <BrandLogo lang={lang} variant="header" />
          </button>

          {/* Desktop Quick Nav Links */}
          <nav
            aria-label={t.footer.quickLinksTitle}
            className="hidden xl:flex items-center gap-6 text-sm font-medium text-[#C8CBD4]"
          >
            <button
              type="button"
              onClick={() => handleNavClick('home')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'home' ? 'text-white font-bold' : ''
              }`}
            >
              {t.nav.home}
            </button>
            <button
              type="button"
              onClick={() => handleNavClick('discover')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'discover' ? 'text-white font-bold' : ''
              }`}
            >
              {t.nav.discover}
            </button>
            <button
              type="button"
              onClick={() => handleNavClick('about')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'about' ? 'text-white font-bold' : ''
              }`}
            >
              {t.nav.appFeatures}
            </button>
            <button
              type="button"
              onClick={() => handleNavClick('partnerships')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'partnerships' ? 'text-white font-bold' : ''
              }`}
            >
              {t.nav.partnerships}
            </button>
          </nav>

          {/* Action Zone: Desktop Language Switch + Prominent Red Download Button (Coming Soon trigger) + Side Menu Button */}
          <div className="flex items-center gap-1.5 sm:gap-3 shrink-0">
            {/* Desktop/Tablet Header Language Toggle Button (On small mobile, language toggle sits in the utility bar right below & inside drawer to prevent overflow) */}
            <button
              type="button"
              onClick={onToggleLanguage}
              className="hidden md:inline-flex px-3 py-2 rounded-xl bg-[#141318] hover:bg-[#1E1C24] border border-[#2C2A35] text-xs font-semibold text-[#E5E7EB] hover:text-white items-center gap-1.5 transition-colors cursor-pointer shrink-0"
            >
              <Globe className="w-3.5 h-3.5 text-[#F87171] shrink-0" />
              <span>{t.nav.switchLang}</span>
            </button>

            {/* Prominent Red Button (Strictly a button, not an external/fake APK link): "حمّل التطبيق الآن" / "Download App Now" */}
            <button
              type="button"
              onClick={onRequestAppDownload}
              aria-haspopup="dialog"
              className="px-2.5 sm:px-5 py-2 sm:py-3 rounded-full bg-gradient-to-b from-[#F42A4B] to-[#D41736] hover:from-[#FF3858] hover:to-[#E11D38] text-white font-bold text-[11px] sm:text-sm leading-tight shadow-[0_0_24px_rgba(244,42,75,0.48)] border border-[#FF5E77]/40 flex items-center gap-1 sm:gap-2 transition-transform active:scale-95 cursor-pointer shrink-0"
            >
              <Download className="w-3 h-3 sm:w-4 sm:h-4 shrink-0" />
              <span className="text-center leading-tight whitespace-nowrap">
                {t.nav.downloadAppNow}
              </span>
            </button>

            {/* Side Menu Icon Button */}
            <button
              type="button"
              onClick={() => setDrawerOpen(true)}
              aria-label={t.nav.openMenu}
              className="w-9 h-9 sm:w-12 sm:h-12 rounded-xl sm:rounded-2xl bg-[#141318] hover:bg-[#1E1C24] border border-[#2C2A35] text-[#E5E7EB] flex items-center justify-center transition-colors cursor-pointer shrink-0"
            >
              <Menu className="w-4 h-4 sm:w-6 sm:h-6" />
            </button>
          </div>
        </div>
      </header>

      {/* Side Navigation Drawer */}
      {drawerOpen && (
        <div
          dir={isAr ? 'rtl' : 'ltr'}
          className="fixed inset-0 z-50 flex justify-end bg-black/75 backdrop-blur-xs"
          onClick={() => setDrawerOpen(false)}
        >
          <aside
            className={`w-full max-w-xs bg-[#0B0609] ${
              isAr ? 'border-r' : 'border-l'
            } border-[#2E121B] h-full p-6 flex flex-col justify-between overflow-y-auto shadow-2xl`}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="space-y-6">
              {/* Drawer Header */}
              <div className="flex items-center justify-between border-b border-[#251017] pb-4">
                <div className="flex items-center gap-2.5">
                  <img
                    src="/brand/drama-plus-icon.png"
                    alt="Drama Plus"
                    className="w-9 h-9 rounded-xl object-contain"
                  />
                  <div dir="ltr" className="font-display font-bold text-lg">
                    <span className="text-white">Drama </span>
                    <span className="text-[#E11D38]">Plus</span>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => setDrawerOpen(false)}
                  aria-label={t.nav.closeMenu}
                  className="w-9 h-9 rounded-xl bg-[#161218] border border-[#2C2229] text-[#C8CBD4] hover:text-white flex items-center justify-center cursor-pointer"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>

              {/* Quick Links List */}
              <div className="space-y-2">
                <div className="text-xs font-bold text-[#8F7A7E] px-2">
                  {t.footer.quickLinksTitle}
                </div>
                <nav className="flex flex-col space-y-1 text-base font-medium">
                  <button
                    type="button"
                    onClick={() => handleNavClick('home')}
                    className={`text-start px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'home'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    {t.nav.home}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('discover')}
                    className={`text-start px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'discover'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    {t.nav.discover}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('about')}
                    className={`text-start px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'about'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    {t.nav.appFeatures}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('partnerships')}
                    className={`text-start px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'partnerships'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    {t.nav.partnerships}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('contact')}
                    className={`text-start px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'contact'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    {t.nav.contact}
                  </button>
                </nav>
              </div>

              {/* Legal & Compliance Links */}
              <div className="space-y-2 pt-2 border-t border-[#220E14]">
                <div className="text-xs font-bold text-[#8F7A7E] px-2">
                  {t.footer.legalTitle}
                </div>
                <nav className="flex flex-col space-y-1 text-sm font-medium">
                  <button
                    type="button"
                    onClick={() => handleNavClick('legal', 'privacy')}
                    className="text-start px-3 py-2 rounded-lg text-[#B8A6A9] hover:bg-[#170A0F] hover:text-white transition-colors cursor-pointer"
                  >
                    {t.footer.privacyPolicy}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('legal', 'terms')}
                    className="text-start px-3 py-2 rounded-lg text-[#B8A6A9] hover:bg-[#170A0F] hover:text-white transition-colors cursor-pointer"
                  >
                    {t.footer.termsOfService}
                  </button>
                </nav>
              </div>
            </div>

            {/* Bottom Actions inside Drawer */}
            <div className="space-y-3 pt-6 border-t border-[#220E14]">
              {onOpenMobilePreview && (
                <button
                  type="button"
                  onClick={() => {
                    setDrawerOpen(false);
                    onOpenMobilePreview();
                  }}
                  className="w-full py-2.5 px-4 rounded-xl bg-[#181016] hover:bg-[#24151F] border border-[#3B1926] text-xs font-semibold text-[#F87171] flex items-center justify-center gap-2 cursor-pointer"
                >
                  <Smartphone className="w-4 h-4 shrink-0" />
                  <span>{t.nav.mobilePreviewBtn}</span>
                </button>
              )}

              <button
                type="button"
                onClick={() => {
                  setDrawerOpen(false);
                  onRequestAppDownload();
                }}
                aria-haspopup="dialog"
                className="w-full py-3 px-4 rounded-xl bg-gradient-to-b from-[#F42A4B] to-[#D41736] text-white text-sm font-bold flex items-center justify-center gap-2 shadow-[0_0_20px_rgba(244,42,75,0.35)] cursor-pointer"
              >
                <Download className="w-4 h-4 shrink-0" />
                <span>{t.nav.downloadAppNow}</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  onToggleLanguage();
                  setDrawerOpen(false);
                }}
                className="w-full py-2 text-xs font-medium text-[#9CA3AF] hover:text-white text-center cursor-pointer"
              >
                {t.nav.switchLang}
              </button>
            </div>
          </aside>
        </div>
      )}
    </>
  );
};
