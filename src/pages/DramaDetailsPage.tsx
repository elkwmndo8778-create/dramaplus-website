import React from 'react';
import { Play, ArrowLeft, ArrowRight } from 'lucide-react';
import { DramaSeries, Language, PageRoute } from '../types/drama';
import { UI_TEXT } from '../data/translations';
import { ResilientImage } from '../components/ResilientImage';

interface DramaDetailsPageProps {
  lang: Language;
  series: DramaSeries;
  onWatchEpisode: (seriesId: string, episodeNumber: number) => void;
  onNavigate: (route: PageRoute) => void;
}

export const DramaDetailsPage: React.FC<DramaDetailsPageProps> = ({
  lang,
  series,
  onWatchEpisode,
  onNavigate,
}) => {
  const t = UI_TEXT[lang].details;
  const BackIcon = lang === 'ar' ? ArrowRight : ArrowLeft;

  return (
    <div className="max-w-[1280px] mx-auto px-4 sm:px-8 py-10 space-y-14">
      {/* Back to Catalog Link */}
      <div>
        <button
          type="button"
          onClick={() => onNavigate('discover')}
          className="inline-flex items-center gap-2 text-xs font-medium text-[#B8A6A9] hover:text-white transition-colors cursor-pointer"
        >
          <BackIcon className="w-4 h-4" />
          <span>{t.backToCatalog}</span>
        </button>
      </div>

      {/* Top Split: Vertical 3:4 Poster + Series Dossier & Primary CTA */}
      <section className="grid grid-cols-1 lg:grid-cols-12 gap-8 lg:gap-12 items-start">
        {/* Left 4 Columns: 3:4 Theatrical Poster */}
        <div className="lg:col-span-4">
          <div className="aspect-[3/4] w-full max-w-sm mx-auto lg:mx-0 rounded-lg overflow-hidden border border-[#32141B] bg-[#14060A]">
            <ResilientImage
              src={series.posterUrl}
              alt={series.title[lang]}
              className="w-full h-full object-cover"
            />
          </div>
        </div>

        {/* Right 8 Columns: Synopsis, Unboxed Metadata & Production Dossier */}
        <div className="lg:col-span-8 space-y-8">
          <div className="space-y-4 border-b border-[#240F14] pb-6">
            {/* Unboxed Metadata Line */}
            <div className="flex flex-wrap items-center gap-2 text-xs text-[#D97706] font-mono-tabular">
              <span className="font-sans font-medium">
                {series.genreLabel[lang]}
              </span>
              <span aria-hidden="true">·</span>
              <span>{series.releaseYear}</span>
              <span aria-hidden="true">·</span>
              <span>
                {series.totalEpisodes}{' '}
                {lang === 'en' ? 'Episodes' : 'حلقات'}
              </span>
              <span aria-hidden="true">·</span>
              <span>{series.avgEpisodeDuration[lang]}</span>
              <span aria-hidden="true">·</span>
              <span>{series.maturityRating}</span>
            </div>

            <h1 className="font-display text-3xl sm:text-4xl lg:text-5xl font-bold text-white">
              {series.title[lang]}
            </h1>

            <p className="text-base font-medium text-[#E5D5D7]">
              {series.tagline[lang]}
            </p>

            <div className="pt-2 flex flex-wrap items-center gap-4">
              <button
                type="button"
                onClick={() => onWatchEpisode(series.id, 1)}
                className="px-6 py-3 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-sm font-semibold flex items-center gap-2 transition-colors cursor-pointer whitespace-nowrap shrink-0"
              >
                <Play className="w-4 h-4 fill-current" />
                <span>{t.watchNow}</span>
              </button>

              <button
                type="button"
                onClick={() => onNavigate('partnerships')}
                className="px-4 py-3 rounded-md bg-[#16080C] hover:bg-[#240E14] border border-[#34151D] text-xs font-medium text-[#D4C5C7] hover:text-white transition-colors cursor-pointer whitespace-nowrap shrink-0"
              >
                {series.licensingLabel[lang]}
              </button>
            </div>
          </div>

          {/* Synopsis */}
          <div className="space-y-2.5">
            <h2 className="font-display text-lg font-semibold text-white">
              {t.synopsisTitle}
            </h2>
            <p className="text-sm sm:text-base text-[#D4C5C7] leading-relaxed">
              {series.synopsis[lang]}
            </p>
          </div>

          {/* Production & Distribution Specifications Grid */}
          <div className="space-y-4 pt-2">
            <h2 className="font-display text-lg font-semibold text-white">
              {t.productionSpecsTitle}
            </h2>
            <dl className="grid grid-cols-1 sm:grid-cols-2 gap-4 bg-[#100609] border border-[#261015] rounded-lg p-5 text-xs">
              <div>
                <dt className="text-[#8F7A7E] mb-1">{t.originLabel}</dt>
                <dd className="text-white font-medium">
                  {series.originLocation[lang]}
                </dd>
              </div>
              <div>
                <dt className="text-[#8F7A7E] mb-1">{t.studioLabel}</dt>
                <dd className="text-white font-medium">
                  {series.productionStudio[lang]}
                </dd>
              </div>
              <div>
                <dt className="text-[#8F7A7E] mb-1">{t.directorLabel}</dt>
                <dd className="text-white font-medium">
                  {series.director[lang]}
                </dd>
              </div>
              <div>
                <dt className="text-[#8F7A7E] mb-1">{t.castLabel}</dt>
                <dd className="text-white font-medium">
                  {series.cast.map((c) => c[lang]).join(' · ')}
                </dd>
              </div>
              <div>
                <dt className="text-[#8F7A7E] mb-1">{t.licensingModelLabel}</dt>
                <dd className="text-[#F59E0B] font-medium">
                  {series.licensingLabel[lang]}
                </dd>
              </div>
              <div>
                <dt className="text-[#8F7A7E] mb-1">{t.audioSubtitlesLabel}</dt>
                <dd className="text-white font-medium">
                  {series.audioLanguages[lang]} / {series.subtitleLanguages[lang]}
                </dd>
              </div>
            </dl>
            <p className="text-xs text-[#8F7A7E]">{lang === 'en' ? 'Publication and distribution rights are verified for this title.' : 'تم التحقق من النشر وحقوق التوزيع لهذا العمل.'}</p>
          </div>
        </div>
      </section>

      {/* Episode Guide & Listings */}
      <section className="space-y-6 pt-4 border-t border-[#240F14]">
        <div className="flex items-center justify-between">
          <h2 className="font-display text-2xl font-bold text-white">
            {t.episodesTitle}
          </h2>
          <span className="text-xs font-mono-tabular text-[#9E888C]">
            {series.episodes.length}{' '}
            {lang === 'en' ? 'Episodes Available' : 'حلقات متاحة'}
          </span>
        </div>

        <div className="divide-y divide-[#220E13] border border-[#261015] rounded-lg bg-[#0E0507] overflow-hidden">
          {series.episodes.map((ep) => (
            <div
              key={ep.id}
              className="p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 hover:bg-[#16080C] transition-colors"
            >
              <div className="space-y-1.5 max-w-2xl">
                <div className="flex flex-wrap items-center gap-2 text-xs text-[#9E888C] font-mono-tabular">
                  <span className="text-[#F59E0B] font-semibold">
                    {t.episodePrefix} {String(ep.number).padStart(2, '0')}
                  </span>
                  <span aria-hidden="true">·</span>
                  <span>{ep.durationFormatted}</span>
                  <span aria-hidden="true">·</span>
                  <span className="font-sans">{ep.sceneLocation[lang]}</span>
                </div>
                <h3 className="font-display text-base font-semibold text-white">
                  {ep.title[lang]}
                </h3>
                <p className="text-xs sm:text-sm text-[#B8A6A9] leading-relaxed">
                  {ep.synopsis[lang]}
                </p>
              </div>

              <button
                type="button"
                onClick={() => onWatchEpisode(series.id, ep.number)}
                className="px-4 py-2.5 rounded-md bg-[#1D0A0F] hover:bg-[#C81E32] border border-[#3A161E] hover:border-[#C81E32] text-white text-xs font-semibold flex items-center gap-2 transition-colors self-start sm:self-center whitespace-nowrap shrink-0 cursor-pointer"
              >
                <Play className="w-3.5 h-3.5 fill-current" />
                <span>{t.playEpisode}</span>
              </button>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
};
