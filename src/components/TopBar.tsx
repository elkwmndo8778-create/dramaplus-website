import React, { useState } from 'react';
import { Download, Menu, X, Smartphone } from 'lucide-react';
import { Language, PageRoute } from '../types/drama';
import { RedCrownIcon } from './BrandLogo';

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
        dir="rtl"
        className="sticky top-0 z-40 bg-[#090508]/95 backdrop-blur-md border-b border-[#2A1018] shadow-[0_6px_30px_rgba(180,18,45,0.12)]"
      >
        {/* Subtle Red Ambient Glow Bar at Top */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 h-full bg-gradient-to-l from-[#4A0D1A]/25 via-[#22070E]/15 to-transparent"
        />

        <div className="relative max-w-[1280px] mx-auto px-3 sm:px-6 h-20 sm:h-22 flex items-center justify-between gap-2 sm:gap-4">
          {/* Right Zone (in RTL): 3D 'D' Icon + Centered Drama Plus Wordmark with Red Crown & Arabic Subtitle */}
          <button
            type="button"
            onClick={() => handleNavClick('home')}
            aria-label="Drama Plus — دراما قصيرة استثنائية"
            className="flex items-center gap-2.5 sm:gap-3.5 text-right cursor-pointer group focus-visible:outline-2 focus-visible:outline-[#E11D38] rounded-xl shrink-0"
          >
            {/* 3D D Icon on the far right */}
            <div className="w-12 h-12 sm:w-14 sm:h-14 rounded-2xl bg-[#13111C] p-1 border border-[#3F1624] shadow-[0_0_22px_rgba(225,29,56,0.35)] flex items-center justify-center shrink-0">
              <img
                src="/brand/drama-plus-icon.png"
                alt="Drama Plus D Icon"
                width={54}
                height={54}
                className="w-full h-full object-contain rounded-xl"
              />
            </div>

            {/* Drama Plus Wordmark + Red Crown + "دراما قصيرة استثنائية" */}
            <div className="flex flex-col items-end">
              <div
                dir="ltr"
                className="relative inline-flex items-baseline gap-1.5 font-display font-extrabold tracking-tight leading-none pt-3"
              >
                <span className="text-white text-[21px] sm:text-[28px]">
                  Drama
                </span>
                <span className="relative inline-block text-[#E11D38] text-[21px] sm:text-[28px]">
                  <RedCrownIcon className="absolute -top-3.5 right-0.5 w-5 h-3.5 sm:w-6 sm:h-4 rotate-[8deg]" />
                  Plus
                </span>
              </div>
              <span className="text-[11px] sm:text-xs font-medium text-[#C8CBD4] mt-1 whitespace-nowrap">
                دراما قصيرة استثنائية
              </span>
            </div>
          </button>

          {/* Desktop Quick Nav Links (Visible on large screens without crowding mobile layout) */}
          <nav
            aria-label="روابط التنقل الرئيسية"
            className="hidden xl:flex items-center gap-6 text-sm font-medium text-[#C8CBD4]"
          >
            <button
              type="button"
              onClick={() => handleNavClick('home')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'home' ? 'text-white font-bold' : ''
              }`}
            >
              الرئيسية
            </button>
            <button
              type="button"
              onClick={() => handleNavClick('discover')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'discover' ? 'text-white font-bold' : ''
              }`}
            >
              استكشف المسلسلات
            </button>
            <button
              type="button"
              onClick={() => handleNavClick('about')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'about' ? 'text-white font-bold' : ''
              }`}
            >
              مميزات التطبيق
            </button>
            <button
              type="button"
              onClick={() => handleNavClick('partnerships')}
              className={`hover:text-white transition-colors cursor-pointer whitespace-nowrap ${
                currentRoute === 'partnerships' ? 'text-white font-bold' : ''
              }`}
            >
              بوابة الشركاء والإنتاج
            </button>
          </nav>

          {/* Left Zone (in RTL): Prominent Red Download Button + Side Menu Button */}
          <div className="flex items-center gap-2.5 sm:gap-3 shrink-0">
            {/* Prominent Red Button: "حمّل التطبيق الآن" */}
            <button
              type="button"
              onClick={onRequestAppDownload}
              className="px-4 sm:px-5 py-2.5 sm:py-3 rounded-full bg-gradient-to-b from-[#F42A4B] to-[#D41736] hover:from-[#FF3858] hover:to-[#E11D38] text-white font-bold text-xs sm:text-sm leading-tight shadow-[0_0_24px_rgba(244,42,75,0.48)] border border-[#FF5E77]/40 flex items-center gap-2 transition-transform active:scale-95 cursor-pointer shrink-0"
            >
              <Download className="w-3.5 h-3.5 sm:w-4 sm:h-4 shrink-0" />
              <span className="text-center leading-snug">
                حمّل التطبيق الآن
              </span>
            </button>

            {/* Side Menu Icon Button (Far Left in RTL) */}
            <button
              type="button"
              onClick={() => setDrawerOpen(true)}
              aria-label="فتح القائمة الجانبية"
              className="w-11 h-11 sm:w-12 sm:h-12 rounded-2xl bg-[#141318] hover:bg-[#1E1C24] border border-[#2C2A35] text-[#E5E7EB] flex items-center justify-center transition-colors cursor-pointer shrink-0"
            >
              <Menu className="w-5 h-5 sm:w-6 sm:h-6" />
            </button>
          </div>
        </div>
      </header>

      {/* Side Navigation Drawer */}
      {drawerOpen && (
        <div
          dir="rtl"
          className="fixed inset-0 z-50 flex justify-end bg-black/75 backdrop-blur-xs"
          onClick={() => setDrawerOpen(false)}
        >
          <aside
            className="w-full max-w-xs bg-[#0B0609] border-r border-[#2E121B] h-full p-6 flex flex-col justify-between overflow-y-auto shadow-2xl"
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
                  aria-label="إغلاق القائمة"
                  className="w-9 h-9 rounded-xl bg-[#161218] border border-[#2C2229] text-[#C8CBD4] hover:text-white flex items-center justify-center cursor-pointer"
                >
                  <X className="w-5 h-5" />
                </button>
              </div>

              {/* Quick Links List */}
              <div className="space-y-2">
                <div className="text-xs font-bold text-[#8F7A7E] px-2">
                  روابط سريعة
                </div>
                <nav className="flex flex-col space-y-1 text-base font-medium">
                  <button
                    type="button"
                    onClick={() => handleNavClick('home')}
                    className={`text-right px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'home'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    الرئيسية
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('discover')}
                    className={`text-right px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'discover'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    استكشف المسلسلات
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('about')}
                    className={`text-right px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'about'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    مميزات التطبيق
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('partnerships')}
                    className={`text-right px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'partnerships'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    بوابة الشركاء والإنتاج
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('contact')}
                    className={`text-right px-3 py-2.5 rounded-lg transition-colors cursor-pointer ${
                      currentRoute === 'contact'
                        ? 'bg-[#250C14] text-white font-bold'
                        : 'text-[#D1D5DB] hover:bg-[#170A0F] hover:text-white'
                    }`}
                  >
                    تواصل معنا
                  </button>
                </nav>
              </div>

              {/* Legal & Compliance Links */}
              <div className="space-y-2 pt-2 border-t border-[#220E14]">
                <div className="text-xs font-bold text-[#8F7A7E] px-2">
                  القوانين والامتثال
                </div>
                <nav className="flex flex-col space-y-1 text-sm font-medium">
                  <button
                    type="button"
                    onClick={() => handleNavClick('legal', 'privacy')}
                    className="text-right px-3 py-2 rounded-lg text-[#B8A6A9] hover:bg-[#170A0F] hover:text-white transition-colors cursor-pointer"
                  >
                    سياسة الخصوصية (Privacy Policy)
                  </button>
                  <button
                    type="button"
                    onClick={() => handleNavClick('legal', 'terms')}
                    className="text-right px-3 py-2 rounded-lg text-[#B8A6A9] hover:bg-[#170A0F] hover:text-white transition-colors cursor-pointer"
                  >
                    شروط الاستخدام (Terms of Service)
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
                  <Smartphone className="w-4 h-4" />
                  <span>معاينة الهيدر والفوتر على الهاتف</span>
                </button>
              )}

              <button
                type="button"
                onClick={() => {
                  setDrawerOpen(false);
                  onRequestAppDownload();
                }}
                className="w-full py-3 px-4 rounded-xl bg-gradient-to-b from-[#F42A4B] to-[#D41736] text-white text-sm font-bold flex items-center justify-center gap-2 shadow-[0_0_20px_rgba(244,42,75,0.35)] cursor-pointer"
              >
                <Download className="w-4 h-4" />
                <span>حمّل التطبيق الآن</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  onToggleLanguage();
                  setDrawerOpen(false);
                }}
                className="w-full py-2 text-xs font-medium text-[#9CA3AF] hover:text-white text-center cursor-pointer"
              >
                {lang === 'ar'
                  ? 'Switch Interface to English'
                  : 'تغيير لغة الواجهة إلى العربية'}
              </button>
            </div>
          </aside>
        </div>
      )}
    </>
  );
};
