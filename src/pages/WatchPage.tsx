import React from 'react';
import { ArrowLeft, ArrowRight, Play } from 'lucide-react';
import { DramaSeries, Language, PageRoute } from '../types/drama';
import { UI_TEXT } from '../data/translations';
import { CinemaPreviewPlayer } from '../components/CinemaPreviewPlayer';

interface WatchPageProps {
  lang: Language;
  series: DramaSeries;
  activeEpisodeNumber: number;
  onSelectEpisode: (episodeNumber: number) => void;
  onBackToDetails: (seriesId: string) => void;
  onNavigate: (route: PageRoute) => void;
}

export const WatchPage: React.FC<WatchPageProps> = ({
  lang,
  series,
  activeEpisodeNumber,
  onSelectEpisode,
  onBackToDetails,
  onNavigate,
}) => {
  const t = UI_TEXT[lang].watch;
  const BackIcon = lang === 'ar' ? ArrowRight : ArrowLeft;

  const currentEpisode =
    series.episodes.find((ep) => ep.number === activeEpisodeNumber) ||
    series.episodes[0];

  return (
    <div className="max-w-[1280px] mx-auto px-4 sm:px-8 py-8 space-y-8">
      {/* Top Breadcrumb & Back Action */}
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-[#240F14] pb-4">
        <button
          type="button"
          onClick={() => onBackToDetails(series.id)}
          className="inline-flex items-center gap-2 text-xs font-medium text-[#B8A6A9] hover:text-white transition-colors cursor-pointer"
        >
          <BackIcon className="w-4 h-4" />
          <span>
            {t.backToSeries}: {series.title[lang]}
          </span>
        </button>

        <div className="flex items-center gap-2 text-xs text-[#9E888C] font-mono-tabular">
          <span>{series.genreLabel[lang]}</span>
          <span aria-hidden="true">·</span>
          <span>
            {lang === 'en'
              ? `Episode ${currentEpisode.number} of ${series.episodes.length}`
              : `الحلقة ${currentEpisode.number} من ${series.episodes.length}`}
          </span>
        </div>
      </div>

      {/* Main Theater Grid: Player on Left (8 cols) + Episode Navigation on Right (4 cols) */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
        {/* Left 8 Columns: Interactive Video Player Interface & Episode Synopsis */}
        <div className="lg:col-span-8 space-y-6">
          <CinemaPreviewPlayer
            series={series}
            episode={currentEpisode}
            lang={lang}
            onSelectEpisode={onSelectEpisode}
          />

          {/* Active Episode Details Block */}
          <div className="p-6 rounded-lg bg-[#100609] border border-[#261015] space-y-3">
            <div className="flex flex-wrap items-center gap-2 text-xs text-[#F59E0B] font-mono-tabular">
              <span>
                {lang === 'en'
                  ? `EPISODE ${String(currentEpisode.number).padStart(2, '0')}`
                  : `الحلقة ${String(currentEpisode.number).padStart(2, '0')}`}
              </span>
              <span aria-hidden="true">·</span>
              <span>{currentEpisode.durationFormatted}</span>
              <span aria-hidden="true">·</span>
              <span className="font-sans text-[#B8A6A9]">
                {t.sceneLocationLabel}: {currentEpisode.sceneLocation[lang]}
              </span>
            </div>

            <h1 className="font-display text-2xl font-bold text-white">
              {currentEpisode.title[lang]}
            </h1>

            <p className="text-sm text-[#D4C5C7] leading-relaxed">
              {currentEpisode.synopsis[lang]}
            </p>

            <div className="pt-3 border-t border-[#220E13] flex flex-wrap items-center justify-between gap-3 text-xs text-[#8F7A7E]">
              <span>
                {series.productionStudio[lang]} · {series.licensingLabel[lang]}
              </span>
              <button
                type="button"
                onClick={() => onNavigate('contact')}
                className="text-[#F59E0B] hover:underline font-medium cursor-pointer"
              >
                {t.licensingInquiries} →
              </button>
            </div>
          </div>
        </div>

        {/* Right 4 Columns: Episode Navigation List */}
        <aside className="lg:col-span-4 bg-[#100609] border border-[#261015] rounded-lg overflow-hidden">
          <div className="px-5 py-4 border-b border-[#240F14] flex items-center justify-between">
            <h2 className="font-display text-base font-semibold text-white">
              {t.episodeListTitle}
            </h2>
            <span className="text-xs font-mono-tabular text-[#8F7A7E]">
              {series.episodes.length}{' '}
              {lang === 'en' ? 'Episodes' : 'حلقات'}
            </span>
          </div>

          <div className="divide-y divide-[#1F0C11] max-h-[540px] overflow-y-auto">
            {series.episodes.map((ep) => {
              const isCurrent = ep.number === currentEpisode.number;
              return (
                <button
                  key={ep.id}
                  type="button"
                  onClick={() => onSelectEpisode(ep.number)}
                  className={`w-full text-start p-4 transition-colors flex items-start justify-between gap-3 cursor-pointer ${
                    isCurrent
                      ? 'bg-[#220B11] text-white'
                      : 'hover:bg-[#17080C] text-[#B8A6A9]'
                  }`}
                >
                  <div className="space-y-1">
                    <div className="flex items-center gap-2 text-xs font-mono-tabular">
                      <span
                        className={
                          isCurrent
                            ? 'text-[#F59E0B] font-semibold'
                            : 'text-[#8F7A7E]'
                        }
                      >
                        {String(ep.number).padStart(2, '0')}
                      </span>
                      <span aria-hidden="true">·</span>
                      <span className="text-[#8F7A7E]">
                        {ep.durationFormatted}
                      </span>
                      {isCurrent && (
                        <>
                          <span aria-hidden="true">·</span>
                          <span className="font-sans text-[11px] text-[#C81E32] font-semibold">
                            {t.nowPlaying}
                          </span>
                        </>
                      )}
                    </div>
                    <div className="font-display text-sm font-medium text-white">
                      {ep.title[lang]}
                    </div>
                    <p className="text-xs text-[#8F7A7E] line-clamp-1">
                      {ep.sceneLocation[lang]}
                    </p>
                  </div>

                  <div
                    className={`w-7 h-7 rounded-full flex items-center justify-center shrink-0 mt-1 ${
                      isCurrent
                        ? 'bg-[#C81E32] text-white'
                        : 'bg-[#1A0A0E] text-[#8F7A7E]'
                    }`}
                  >
                    <Play className="w-3 h-3 fill-current" />
                  </div>
                </button>
              );
            })}
          </div>
        </aside>
      </div>
    </div>
  );
};
