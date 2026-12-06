import React from 'react';
import { Language, PageRoute } from '../types/drama';
import { BrandLogo } from './BrandLogo';

interface FooterProps {
  lang: Language;
  onNavigate: (route: PageRoute, legalSection?: 'privacy' | 'terms') => void;
  onToggleLanguage: () => void;
  onRequestAppDownload: () => void;
}

export const Footer: React.FC<FooterProps> = ({
  onNavigate,
  onRequestAppDownload,
}) => {
  return (
    <footer
      dir="rtl"
      className="relative bg-[#070507] border-t border-[#240D14] text-[#9CA3AF] mt-20 overflow-hidden"
    >
      {/* Subtle top red ambient glow */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-0 top-0 h-28 bg-gradient-to-b from-[#3A0B17]/20 to-transparent"
      />

      <div className="relative max-w-[1140px] mx-auto px-5 sm:px-8 py-12 sm:py-16 space-y-10 text-right">
        {/* 1. Brand Logo + https://dramaplusapp.com + Platform Description + Support Email */}
        <div className="space-y-6 max-w-2xl">
          <div>
            <button
              type="button"
              onClick={() => onNavigate('home')}
              aria-label="Drama Plus — https://dramaplusapp.com"
              className="inline-flex items-center cursor-pointer focus-visible:outline-2 focus-visible:outline-[#E11D38] rounded-xl"
            >
              <BrandLogo variant="footer" />
            </button>
          </div>

          <p className="text-base sm:text-lg text-[#A1A6B4] leading-[1.85] font-normal">
            منصة البث الرقمي الرائدة للمسلسلات القصيرة والعمودية في العالم العربي. نقدم تجربة مشاهدة مبتكرة تجمع بين الجودة السينمائية والسرعة.
          </p>

          <div className="flex flex-wrap items-center gap-2 text-base sm:text-lg pt-1">
            <span className="text-[#9CA3AF]">الدعم الفني والاستفسارات:</span>
            <a
              href="mailto:support@dramaplusapp.com"
              dir="ltr"
              className="font-medium text-[#F87171] hover:text-[#FCA5A5] underline underline-offset-4 transition-colors"
            >
              support@dramaplusapp.com
            </a>
          </div>
        </div>

        {/* 2. Quick Links (روابط سريعة) */}
        <div className="space-y-4 pt-2">
          <h3 className="font-display text-lg sm:text-xl font-bold text-white">
            روابط سريعة
          </h3>
          <ul className="space-y-3.5 text-base sm:text-lg text-[#9CA3AF]">
            <li>
              <button
                type="button"
                onClick={() => onNavigate('home')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                الرئيسية
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('discover')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                استكشف المسلسلات
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('about')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                مميزات التطبيق
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('partnerships')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                بوابة الشركاء والإنتاج
              </button>
            </li>
          </ul>
        </div>

        {/* 3. Laws & Compliance (القوانين والامتثال) */}
        <div className="space-y-4 pt-2">
          <h3 className="font-display text-lg sm:text-xl font-bold text-white">
            القوانين والامتثال
          </h3>
          <ul className="space-y-3.5 text-base sm:text-lg text-[#9CA3AF]">
            <li>
              <button
                type="button"
                onClick={() => onNavigate('legal', 'privacy')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                سياسة الخصوصية (Privacy Policy)
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={() => onNavigate('legal', 'terms')}
                className="hover:text-white transition-colors cursor-pointer"
              >
                شروط الاستخدام (Terms of Service)
              </button>
            </li>
            <li>
              <button
                type="button"
                onClick={onRequestAppDownload}
                className="text-[#F87171] hover:text-white transition-colors cursor-pointer font-medium"
              >
                تحميل التطبيق الرسمي
              </button>
            </li>
          </ul>
        </div>

        {/* 4. Company Details (بيانات الشركة) */}
        <div className="pt-8 border-t border-[#1D0D13] space-y-3 text-sm sm:text-base text-[#9CA3AF]">
          <div className="flex flex-wrap items-center gap-x-6 gap-y-2">
            <div>
              <span className="text-[#7E8494]">اسم المنصة: </span>
              <span className="text-white font-semibold">Drama Plus</span>
            </div>
            <div>
              <span className="text-[#7E8494]">المقر الرئيسي: </span>
              <span className="text-white font-medium">مدينة الكويت، الكويت</span>
            </div>
            <div>
              <span className="text-[#7E8494]">الموقع: </span>
              <a
                href="https://dramaplusapp.com"
                dir="ltr"
                className="font-mono-tabular text-[#F87171] hover:underline"
              >
                https://dramaplusapp.com
              </a>
            </div>
          </div>
          <p className="text-xs text-[#6B7280] pt-1">
            © 2026 Drama Plus (https://dramaplusapp.com) — مدينة الكويت، الكويت. جميع الحقوق محفوظة.
          </p>
        </div>
      </div>
    </footer>
  );
};
