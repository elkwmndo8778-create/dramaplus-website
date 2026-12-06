import React, { useState } from 'react';
import { Film } from 'lucide-react';

interface ResilientImageProps {
  src: string;
  alt: string;
  className?: string;
}

export const ResilientImage: React.FC<ResilientImageProps> = ({
  src,
  alt,
  className = '',
}) => {
  const [hasError, setHasError] = useState(false);

  if (hasError || !src) {
    return (
      <div
        className={`flex flex-col items-center justify-center bg-gradient-to-br from-[#2A0810] via-[#140508] to-[#070506] text-[#D4C5C7] p-6 text-center select-none ${className}`}
        role="img"
        aria-label={alt}
      >
        <Film className="w-8 h-8 text-[#C81E32] mb-2 opacity-80" />
        <span className="text-xs font-medium tracking-wide text-[#E5D5D7] line-clamp-2">
          {alt}
        </span>
      </div>
    );
  }

  return (
    <img
      src={src}
      alt={alt}
      referrerPolicy="no-referrer"
      loading="lazy"
      onError={() => setHasError(true)}
      className={className}
    />
  );
};
