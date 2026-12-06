import React from 'react';
import { Language } from '../types/drama';

interface BrandLogoProps {
  lang?: Language;
  /**
   * 'header': Shows 3D D icon + Drama Plus (with red crown over Plus) + "دراما قصيرة استثنائية" below.
   * 'footer': Shows 3D D icon + Drama Plus (with red crown over Plus) + "https://dramaplusapp.com" below.
   * 'compact': Shows 3D D icon + Drama Plus (with red crown).
   */
  variant?: 'header' | 'footer' | 'compact';
  className?: string;
}

export const RedCrownIcon: React.FC<{ className?: string }> = ({
  className = 'w-6 h-4',
}) => (
  <svg
    viewBox="0 0 32 22"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    className={className}
    aria-hidden="true"
  >
    {/* Three Crown Tip Pearls */}
    <circle cx="4" cy="5" r="2.2" fill="#EF233C" />
    <circle cx="16" cy="2.5" r="2.4" fill="#EF233C" />
    <circle cx="28" cy="5" r="2.2" fill="#EF233C" />
    {/* Crown Body */}
    <path
      d="M4.5 8L10.5 14L16 6L21.5 14L27.5 8L25 19H7L4.5 8Z"
      fill="#E11D38"
    />
    {/* Crown Base Bar */}
    <rect x="6.5" y="19.5" width="19" height="2" rx="1" fill="#B91C1C" />
  </svg>
);

export const BrandLogo: React.FC<BrandLogoProps> = ({
  variant = 'header',
  className = '',
}) => {
  const isFooter = variant === 'footer';

  return (
    <div
      dir="rtl"
      className={`inline-flex items-center gap-3 sm:gap-3.5 select-none shrink-0 ${className}`}
    >
      {/* Approved 3D 'D' Icon on the right in RTL */}
      <div
        className={`relative shrink-0 rounded-2xl bg-[#13111C] p-1 border border-[#3A1524] shadow-[0_0_22px_rgba(225,29,56,0.32)] ${
          isFooter ? 'w-14 h-14 sm:w-16 sm:h-16' : 'w-12 h-12 sm:w-14 sm:h-14'
        } flex items-center justify-center overflow-hidden`}
      >
        <img
          src="/brand/drama-plus-icon.png"
          alt="Drama Plus D Icon"
          width={56}
          height={56}
          className="w-full h-full object-contain rounded-xl"
        />
      </div>

      {/* Wordmark Column: Drama (White) + Plus (Red with Red Crown above) + Subtitle below */}
      <div className="flex flex-col items-end text-right">
        <div
          dir="ltr"
          className="relative inline-flex items-baseline gap-1.5 font-display font-extrabold tracking-tight leading-none pt-3"
        >
          <span
            className={`text-white ${
              isFooter
                ? 'text-2xl sm:text-[30px]'
                : 'text-[22px] sm:text-[27px]'
            }`}
          >
            Drama
          </span>
          <span
            className={`relative inline-block text-[#E11D38] ${
              isFooter
                ? 'text-2xl sm:text-[30px]'
                : 'text-[22px] sm:text-[27px]'
            }`}
          >
            {/* Red Crown positioned above "Plus" matching the reference image */}
            <RedCrownIcon
              className={`absolute -top-3.5 right-0.5 rotate-[8deg] ${
                isFooter ? 'w-6 h-4 sm:w-7 sm:h-5' : 'w-5 h-3.5 sm:w-6 sm:h-4'
              }`}
            />
            Plus
          </span>
        </div>

        {/* Subtitle / Domain Line */}
        {variant === 'header' && (
          <span className="text-[11px] sm:text-xs font-medium text-[#C8CBD4] mt-1 tracking-normal whitespace-nowrap">
            دراما قصيرة استثنائية
          </span>
        )}

        {variant === 'footer' && (
          <span
            dir="ltr"
            className="font-mono-tabular text-xs sm:text-sm text-[#9CA3AF] mt-1.5 tracking-wide whitespace-nowrap"
          >
            https://dramaplusapp.com
          </span>
        )}
      </div>
    </div>
  );
};
