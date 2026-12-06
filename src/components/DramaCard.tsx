import React from 'react';
import { Play } from 'lucide-react';
import { DramaSeries, Language } from '../types/drama';
import { ResilientImage } from './ResilientImage';

interface DramaCardProps {
  series: DramaSeries;
  lang: Language;
  onSelectSeries: (seriesId: string) => void;
  onWatchSeries: (seriesId: string, episodeNumber?: number) => void;
}

export const DramaCard: React.FC<DramaCardProps> = ({
  series,
  lang,
  onSelectSeries,
  onWatchSeries,
}) => {
  return (
    <article className="group flex flex-col bg-[#11070A] border border-[#281117] rounded-lg overflow-hidden hover:border-[#6B1D2B] transition-colors">
      {/* Vertical 3:4 Poster Container */}
      <div
        onClick={() => onSelectSeries(series.id)}
        className="relative aspect-[3/4] w-full overflow-hidden bg-[#18080C] cursor-pointer"
      >
        <ResilientImage
          src={series.posterUrl}
          alt={series.title[lang]}
          className="w-full h-full object-cover object-center group-hover:scale-105 transition-transform duration-200 ease-out"
        />
        {/* Measured contrast scrim */}
        <div className="absolute inset-0 bg-gradient-to-t from-[#070506] via-[#070506]/25 to-transparent" />

        {/* Hover / Tap Quick Play Action */}
        <div className="absolute bottom-3 inset-x-3 flex items-center justify-between gap-2">
          <span className="text-xs font-medium text-[#E5D5D7] truncate">
            {series.genreLabel[lang]}
          </span>
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              onWatchSeries(series.id, 1);
            }}
            aria-label={`${lang === 'en' ? 'Watch' : 'شاهد'} ${series.title[lang]}`}
            className="w-9 h-9 rounded-full bg-[#C81E32] hover:bg-[#DC2626] text-white flex items-center justify-center transition-transform duration-150 group-hover:scale-105 shrink-0 cursor-pointer"
          >
            <Play className="w-4 h-4 fill-current" />
          </button>
        </div>
      </div>

      {/* Card Body — Zero-Pill Unboxed Metadata Discipline */}
      <div className="p-4 flex flex-col flex-1 justify-between gap-3">
        <div>
          {/* Unboxed quiet kicker line */}
          <div className="flex flex-wrap items-center gap-1.5 text-xs text-[#9E888C] mb-1.5 font-mono-tabular">
            <span>{series.releaseYear}</span>
            <span aria-hidden="true">·</span>
            <span>
              {series.totalEpisodes} {lang === 'en' ? 'Episodes' : 'حلقات'}
            </span>
            <span aria-hidden="true">·</span>
            <span>{series.avgEpisodeDuration[lang]}</span>
          </div>

          <h3 className="font-display text-base font-semibold text-white group-hover:text-[#F59E0B] transition-colors">
            <button
              type="button"
              onClick={() => onSelectSeries(series.id)}
              className="text-start cursor-pointer focus-visible:outline-none"
            >
              {series.title[lang]}
            </button>
          </h3>

          <p className="text-xs text-[#B8A6A9] mt-1.5 line-clamp-2 leading-relaxed">
            {series.tagline[lang]}
          </p>
        </div>

        {/* Unboxed licensing metadata footer */}
        <div className="pt-2.5 border-t border-[#220E13] flex items-center justify-between text-[11px] text-[#8F7A7E]">
          <span className="truncate">{series.licensingLabel[lang]}</span>
          <span className="font-mono-tabular shrink-0">{series.maturityRating}</span>
        </div>
      </div>
    </article>
  );
};
