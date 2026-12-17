import React from 'react';
import { Play, ArrowUpRight } from 'lucide-react';
import {
  DramaSeries,
  GenreKey,
  Language,
  PageRoute,
} from '../types/drama';
import { GENRE_CATEGORIES } from '../data/catalog';
import { UI_TEXT } from '../data/translations';
import { DramaCard } from '../components/DramaCard';
import { ResilientImage } from '../components/ResilientImage';

interface HomePageProps {
  lang: Language;
  catalog: DramaSeries[];
  onSelectSeries: (seriesId: string) => void;
  onWatchSeries: (seriesId: string, episodeNumber?: number) => void;
  onNavigateDiscoverWithGenre: (genre: GenreKey) => void;
  onNavigate: (route: PageRoute) => void;
}

export const HomePage: React.FC<HomePageProps> = ({
  lang,
  catalog,
  onSelectSeries,
  onWatchSeries,
  onNavigateDiscoverWithGenre,
  onNavigate,
}) => {
  const t = UI_TEXT[lang];
  const heroSeries = catalog[0];
  if (!heroSeries) {
    return (
      <main className="min-h-[60vh] flex items-center justify-center px-4 py-20">
        <section className="max-w-xl text-center space-y-4" aria-live="polite">
          <h1 className="font-display text-2xl sm:text-3xl font-bold text-white">
            {lang === 'en' ? 'The Drama Plus library is being prepared' : 'مكتبة دراما بلس قيد التجهيز'}
          </h1>
          <p className="text-sm sm:text-base text-[#B8A6A9] leading-relaxed">
            {lang === 'en'
              ? 'There are no verified and published series available at the moment. Please check back soon.'
              : 'لا توجد حالياً مسلسلات موثقة ومنشورة. يرجى العودة قريباً.'}
          </p>
          <button
            type="button"
            onClick={() => onNavigate('discover')}
            className="px-5 py-3 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-sm font-semibold transition-colors cursor-pointer"
          >
            {lang === 'en' ? 'Explore catalog' : 'استكشف الكتالوج'}
          </button>
        </section>
      </main>
    );
  }
  const featuredList = catalog.filter((d) => d.isFeatured);
  const latestList = catalog.filter((d) => d.isLatest);

  return (
    <div className="space-y-20">
      {/* 1. Cinematic Hero Section */}
      <section className="relative overflow-hidden border-b border-[#261015] bg-[#070506]">
        {/* 16:9 Backdrop Media Carrier with Measured Contrast Scrims */}
        <div className="relative min-h-[540px] lg:min-h-[620px] flex items-end">
          <div className="absolute inset-0">
            <ResilientImage
              src={heroSeries.backdropUrl}
              alt={heroSeries.title[lang]}
              className="w-full h-full object-cover object-center"
            />
            <div className="absolute inset-0 bg-gradient-to-t from-[#070506] via-[#070506]/70 to-[#070506]/30" />
            <div
              className={`absolute inset-0 ${
                lang === 'ar'
                  ? 'bg-gradient-to-l from-[#070506]/95 via-[#070506]/65 to-transparent'
                  : 'bg-gradient-to-r from-[#070506]/95 via-[#070506]/65 to-transparent'
              }`}
            />
          </div>

          <div className="relative z-10 max-w-[1280px] mx-auto w-full px-4 sm:px-8 pt-24 pb-14">
            <div className="max-w-2xl space-y-5">
              {/* Regional Trust Marker & Demonstration Kicker (Unboxed Text) */}
              <div className="flex flex-wrap items-center gap-2 text-xs font-medium text-[#D97706]">
                <span>{t.hero.kicker}</span>
                <span aria-hidden="true">·</span>
                <span className="text-[#D4C5C7]">{t.hero.featuredLabel}</span>
              </div>

              {/* Hero Display Headline */}
              <h1 className="font-display text-4xl sm:text-5xl lg:text-[56px] font-bold tracking-tight text-white leading-[1.08]">
                {heroSeries.title[lang]}
              </h1>

              {/* Unboxed Series Metadata */}
              <div className="flex flex-wrap items-center gap-2 text-xs sm:text-sm text-[#D4C5C7] font-mono-tabular">
                <span className="font-sans font-medium text-white">
                  {heroSeries.genreLabel[lang]}
                </span>
                <span aria-hidden="true">·</span>
                <span>{heroSeries.releaseYear}</span>
                <span aria-hidden="true">·</span>
                <span>
                  {heroSeries.totalEpisodes}{' '}
                  {lang === 'en' ? 'Episodes' : 'حلقات'} (
                  {heroSeries.avgEpisodeDuration[lang]})
                </span>
                <span aria-hidden="true">·</span>
                <span className="font-sans text-[#F59E0B]">
                  {heroSeries.licensingLabel[lang]}
                </span>
              </div>

              {/* Synopsis */}
              <p className="text-sm sm:text-base text-[#D4C5C7] leading-relaxed max-w-xl">
                {heroSeries.synopsis[lang]}
              </p>

              {/* Focal CTA Actions */}
              <div className="pt-2 flex flex-wrap items-center gap-3.5">
                <button
                  type="button"
                  onClick={() => onWatchSeries(heroSeries.id, 1)}
                  className="px-6 py-3 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-sm font-semibold flex items-center gap-2 transition-colors cursor-pointer whitespace-nowrap shrink-0"
                >
                  <Play className="w-4 h-4 fill-current" />
                  <span>{t.hero.watchFirstEpisode}</span>
                </button>

                <button
                  type="button"
                  onClick={() => onSelectSeries(heroSeries.id)}
                  className="px-5 py-3 rounded-md bg-[#16080C]/90 hover:bg-[#240E14] border border-[#3B1720] text-[#F5F2F2] text-sm font-medium transition-colors cursor-pointer whitespace-nowrap shrink-0"
                >
                  {t.hero.viewSeriesDetails}
                </button>

                <button
                  type="button"
                  onClick={() => onNavigate('partnerships')}
                  className="px-4 py-3 text-sm font-medium text-[#D4C5C7] hover:text-white flex items-center gap-1.5 transition-colors cursor-pointer whitespace-nowrap shrink-0"
                >
                  <span>{t.hero.partnerWithUs}</span>
                  <ArrowUpRight className="w-4 h-4 text-[#D97706]" />
                </button>
              </div>
            </div>
          </div>
        </div>

        {/* Quiet Demonstration Catalog Notice Bar */}
        <div className="bg-[#0E0507] border-t border-[#220E13] px-4 sm:px-8 py-2.5">
          <div className="max-w-[1280px] mx-auto text-xs text-[#9E888C]">
            {lang === 'en' ? 'Only verified and published titles are listed in this catalog.' : 'يعرض هذا الكتالوج الأعمال التي تم التحقق منها ونشرها فقط.'}
          </div>
        </div>
      </section>

      {/* 2. Featured Short Dramas */}
      <section className="max-w-[1280px] mx-auto px-4 sm:px-8 space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4 border-b border-[#220E13] pb-4">
          <div>
            <h2 className="font-display text-2xl sm:text-3xl font-bold text-white">
              {t.home.featuredSectionTitle}
            </h2>
            <p className="text-sm text-[#B8A6A9] mt-1">
              {t.home.featuredSectionSubtitle}
            </p>
          </div>
          <button
            type="button"
            onClick={() => onNavigate('discover')}
            className="text-xs font-semibold text-[#F59E0B] hover:text-[#FBBF24] transition-colors whitespace-nowrap shrink-0 self-start sm:self-end cursor-pointer"
          >
            {t.home.viewAllCatalog} →
          </button>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6">
          {featuredList.map((series) => (
            <DramaCard
              key={series.id}
              series={series}
              lang={lang}
              onSelectSeries={onSelectSeries}
              onWatchSeries={onWatchSeries}
            />
          ))}
        </div>
      </section>

      {/* 3. Curated Drama Categories */}
      <section className="max-w-[1280px] mx-auto px-4 sm:px-8 space-y-6">
        <div className="border-b border-[#220E13] pb-4">
          <h2 className="font-display text-2xl sm:text-3xl font-bold text-white">
            {t.home.categoriesSectionTitle}
          </h2>
          <p className="text-sm text-[#B8A6A9] mt-1">
            {t.home.categoriesSectionSubtitle}
          </p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
          {GENRE_CATEGORIES.filter((g) => g.key !== 'all').map((cat, idx) => {
            const count = catalog.filter((s) => s.genreKey === cat.key).length;
            return (
              <button
                key={cat.key}
                type="button"
                onClick={() => onNavigateDiscoverWithGenre(cat.key)}
                className="group text-start p-5 rounded-lg bg-[#11070A] border border-[#281117] hover:border-[#C81E32] transition-colors flex flex-col justify-between gap-4 cursor-pointer"
              >
                <div className="space-y-2">
                  <div className="flex items-center justify-between text-xs text-[#8F7A7E] font-mono-tabular">
                    <span>0{idx + 1}</span>
                    <span>
                      {count} {lang === 'en' ? 'Published Series' : 'عمل منشور'}
                    </span>
                  </div>
                  <h3 className="font-display text-lg font-semibold text-white group-hover:text-[#F59E0B] transition-colors">
                    {cat.label[lang]}
                  </h3>
                  <p className="text-xs text-[#B8A6A9] leading-relaxed">
                    {cat.description[lang]}
                  </p>
                </div>
                <span className="text-xs font-medium text-[#C81E32] group-hover:translate-x-0.5 transition-transform">
                  {lang === 'en' ? 'Explore Category →' : 'استعرض التصنيف ←'}
                </span>
              </button>
            );
          })}
        </div>
      </section>

      {/* 4. Latest Releases */}
      <section className="max-w-[1280px] mx-auto px-4 sm:px-8 space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4 border-b border-[#220E13] pb-4">
          <div>
            <h2 className="font-display text-2xl sm:text-3xl font-bold text-white">
              {t.home.latestSectionTitle}
            </h2>
            <p className="text-sm text-[#B8A6A9] mt-1">
              {t.home.latestSectionSubtitle}
            </p>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6">
          {latestList.map((series) => (
            <DramaCard
              key={series.id}
              series={series}
              lang={lang}
              onSelectSeries={onSelectSeries}
              onWatchSeries={onWatchSeries}
            />
          ))}
        </div>
      </section>

      {/* 5. B2B Licensing & Revenue-Sharing Partnership Banner */}
      <section className="max-w-[1280px] mx-auto px-4 sm:px-8">
        <div className="p-8 sm:p-10 rounded-lg bg-gradient-to-br from-[#1D080D] via-[#120609] to-[#0A0406] border border-[#3B151E] flex flex-col lg:flex-row items-start lg:items-center justify-between gap-8">
          <div className="space-y-3 max-w-2xl">
            <div className="text-xs font-medium text-[#F59E0B]">
              {lang === 'en'
                ? 'B2B Content Syndication · licensing@dramaplusapp.com'
                : 'توزيع المحتوى والشراكات · licensing@dramaplusapp.com'}
            </div>
            <h2 className="font-display text-2xl sm:text-3xl font-bold text-white">
              {t.home.b2bCalloutTitle}
            </h2>
            <p className="text-sm text-[#D4C5C7] leading-relaxed">
              {t.home.b2bCalloutBody}
            </p>
          </div>

          <button
            type="button"
            onClick={() => onNavigate('partnerships')}
            className="px-6 py-3.5 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-sm font-semibold transition-colors whitespace-nowrap shrink-0 cursor-pointer"
          >
            {t.home.b2bCalloutAction}
          </button>
        </div>
      </section>
    </div>
  );
};
