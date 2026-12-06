import React, { useMemo, useState } from 'react';
import { Search, X } from 'lucide-react';
import {
  DramaSeries,
  GenreKey,
  Language,
  LicensingModelKey,
} from '../types/drama';
import { GENRE_CATEGORIES } from '../data/catalog';
import { UI_TEXT } from '../data/translations';
import { DramaCard } from '../components/DramaCard';

interface DiscoverPageProps {
  lang: Language;
  catalog: DramaSeries[];
  initialGenre?: GenreKey;
  onSelectSeries: (seriesId: string) => void;
  onWatchSeries: (seriesId: string, episodeNumber?: number) => void;
}

export const DiscoverPage: React.FC<DiscoverPageProps> = ({
  lang,
  catalog,
  initialGenre = 'all',
  onSelectSeries,
  onWatchSeries,
}) => {
  const t = UI_TEXT[lang].discover;

  const [searchQuery, setSearchQuery] = useState<string>('');
  const [selectedGenre, setSelectedGenre] = useState<GenreKey>(initialGenre);
  const [selectedLicensing, setSelectedLicensing] =
    useState<LicensingModelKey>('all');

  const filteredCatalog = useMemo(() => {
    return catalog.filter((series) => {
      if (selectedGenre !== 'all' && series.genreKey !== selectedGenre) {
        return false;
      }
      if (
        selectedLicensing !== 'all' &&
        series.licensingKey !== selectedLicensing
      ) {
        return false;
      }
      if (searchQuery.trim() !== '') {
        const q = searchQuery.toLowerCase();
        const matchTitleEn = series.title.en.toLowerCase().includes(q);
        const matchTitleAr = series.title.ar.toLowerCase().includes(q);
        const matchSynopsisEn = series.synopsis.en.toLowerCase().includes(q);
        const matchSynopsisAr = series.synopsis.ar.toLowerCase().includes(q);
        const matchDirector =
          series.director.en.toLowerCase().includes(q) ||
          series.director.ar.toLowerCase().includes(q);
        const matchStudio =
          series.productionStudio.en.toLowerCase().includes(q) ||
          series.productionStudio.ar.toLowerCase().includes(q);

        return (
          matchTitleEn ||
          matchTitleAr ||
          matchSynopsisEn ||
          matchSynopsisAr ||
          matchDirector ||
          matchStudio
        );
      }
      return true;
    });
  }, [catalog, selectedGenre, selectedLicensing, searchQuery]);

  const handleReset = () => {
    setSearchQuery('');
    setSelectedGenre('all');
    setSelectedLicensing('all');
  };

  return (
    <div className="max-w-[1280px] mx-auto px-4 sm:px-8 py-12 space-y-10">
      {/* Page Header */}
      <div className="space-y-3 border-b border-[#240F14] pb-6">
        <h1 className="font-display text-3xl sm:text-4xl font-bold text-white">
          {t.title}
        </h1>
        <p className="text-sm sm:text-base text-[#B8A6A9] max-w-2xl">
          {t.subtitle}
        </p>
        <p className="text-xs text-[#D97706] bg-[#14070B] border border-[#2F121B] rounded-md px-3.5 py-2.5 leading-relaxed">
          {UI_TEXT[lang].demoBanner}
        </p>
      </div>

      {/* Interactive Search & Filter Controls Toolbar */}
      <div className="space-y-5 bg-[#100609] border border-[#281117] p-5 rounded-lg">
        {/* Search Input Row */}
        <div className="relative">
          <Search
            className={`w-4 h-4 text-[#8F7A7E] absolute top-1/2 -translate-y-1/2 ${
              lang === 'ar' ? 'right-3.5' : 'left-3.5'
            }`}
          />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder={t.searchPlaceholder}
            className={`w-full bg-[#070506] border border-[#2D131A] focus:border-[#C81E32] rounded-md py-2.5 text-sm text-white placeholder-[#7D686C] focus:outline-none transition-colors ${
              lang === 'ar' ? 'pr-10 pl-10' : 'pl-10 pr-10'
            }`}
          />
          {searchQuery && (
            <button
              type="button"
              onClick={() => setSearchQuery('')}
              aria-label="Clear search query"
              className={`absolute top-1/2 -translate-y-1/2 text-[#8F7A7E] hover:text-white cursor-pointer ${
                lang === 'ar' ? 'left-3.5' : 'right-3.5'
              }`}
            >
              <X className="w-4 h-4" />
            </button>
          )}
        </div>

        {/* Genre & Licensing Filter Buttons */}
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 pt-1">
          {/* Interactive Genre Filter Segmented Bar */}
          <div className="space-y-1.5">
            <span className="block text-xs font-medium text-[#8F7A7E]">
              {t.genreFilterLabel}
            </span>
            <div className="flex flex-wrap items-center gap-1.5">
              {GENRE_CATEGORIES.map((genre) => (
                <button
                  key={genre.key}
                  type="button"
                  onClick={() => setSelectedGenre(genre.key)}
                  className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    selectedGenre === genre.key
                      ? 'bg-[#C81E32] text-white'
                      : 'bg-[#180A0E] text-[#B8A6A9] hover:text-white hover:bg-[#240F15]'
                  }`}
                >
                  {genre.label[lang]}
                </button>
              ))}
            </div>
          </div>

          {/* Interactive Licensing Model Segmented Bar */}
          <div className="space-y-1.5">
            <span className="block text-xs font-medium text-[#8F7A7E]">
              {t.licensingFilterLabel}
            </span>
            <div className="flex flex-wrap items-center gap-1.5">
              {(
                [
                  { key: 'all', label: t.allLicensing },
                  { key: 'exclusive', label: t.exclusiveLicensing },
                  { key: 'revenue_share', label: t.revenueShareLicensing },
                ] as { key: LicensingModelKey; label: string }[]
              ).map((lic) => (
                <button
                  key={lic.key}
                  type="button"
                  onClick={() => setSelectedLicensing(lic.key)}
                  className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    selectedLicensing === lic.key
                      ? 'bg-[#D97706] text-white'
                      : 'bg-[#180A0E] text-[#B8A6A9] hover:text-white hover:bg-[#240F15]'
                  }`}
                >
                  {lic.label}
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>

      {/* Results Header & Reset */}
      <div className="flex items-center justify-between text-xs text-[#9E888C]">
        <span>{t.resultsCount(filteredCatalog.length)}</span>
        {(selectedGenre !== 'all' ||
          selectedLicensing !== 'all' ||
          searchQuery.trim() !== '') && (
          <button
            type="button"
            onClick={handleReset}
            className="text-[#F59E0B] hover:underline font-medium cursor-pointer"
          >
            {t.resetFilters}
          </button>
        )}
      </div>

      {/* Catalog Grid or Empty State */}
      {filteredCatalog.length > 0 ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6">
          {filteredCatalog.map((series) => (
            <DramaCard
              key={series.id}
              series={series}
              lang={lang}
              onSelectSeries={onSelectSeries}
              onWatchSeries={onWatchSeries}
            />
          ))}
        </div>
      ) : (
        <div className="p-12 rounded-lg bg-[#100609] border border-[#281117] text-center space-y-3">
          <h2 className="font-display text-lg font-semibold text-white">
            {t.noResultsTitle}
          </h2>
          <p className="text-sm text-[#9E888C] max-w-md mx-auto">
            {t.noResultsBody}
          </p>
          <button
            type="button"
            onClick={handleReset}
            className="mt-2 px-4 py-2 rounded-md bg-[#C81E32] hover:bg-[#DC2626] text-white text-xs font-semibold transition-colors cursor-pointer"
          >
            {t.resetFilters}
          </button>
        </div>
      )}
    </div>
  );
};
