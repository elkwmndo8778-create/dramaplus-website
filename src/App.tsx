/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import { useEffect, useState } from 'react';
import { Smartphone, X } from 'lucide-react';
import { GenreKey, Language, PageRoute } from './types/drama';
import { SAMPLE_CATALOG } from './data/catalog';
import { TopBar } from './components/TopBar';
import { Footer } from './components/Footer';
import {
  AppComingSoonModal,
  MobileReferencePreviewCard,
} from './components/MobileHeaderFooterPreviewModal';
import { HomePage } from './pages/HomePage';
import { DiscoverPage } from './pages/DiscoverPage';
import { DramaDetailsPage } from './pages/DramaDetailsPage';
import { WatchPage } from './pages/WatchPage';
import { PartnershipsPage } from './pages/PartnershipsPage';
import { AboutPage } from './pages/AboutPage';
import { ContactPage } from './pages/ContactPage';
import { LegalPage } from './pages/LegalPage';

export default function App() {
  // Default to Arabic ('ar') with RTL layout to match the reference design immediately
  const [lang, setLang] = useState<Language>('ar');
  const [currentRoute, setCurrentRoute] = useState<PageRoute>('home');
  const [selectedSeriesId, setSelectedSeriesId] = useState<string>(
    SAMPLE_CATALOG[0].id
  );
  const [activeEpisodeNumber, setActiveEpisodeNumber] = useState<number>(1);
  const [discoverInitialGenre, setDiscoverInitialGenre] =
    useState<GenreKey>('all');
  const [legalInitialSection, setLegalInitialSection] = useState<
    'privacy' | 'terms'
  >('privacy');
  const [isDownloadModalOpen, setIsDownloadModalOpen] =
    useState<boolean>(false);
  const [isMobilePreviewOpen, setIsMobilePreviewOpen] =
    useState<boolean>(false);

  // Synchronize HTML dir ("rtl" / "ltr") and lang attributes for accessibility and SEO
  useEffect(() => {
    const htmlEl = document.documentElement;
    htmlEl.lang = lang;
    htmlEl.dir = lang === 'ar' ? 'rtl' : 'ltr';
  }, [lang]);

  // Synchronize document title per route and language
  useEffect(() => {
    const selectedSeries =
      SAMPLE_CATALOG.find((s) => s.id === selectedSeriesId) ||
      SAMPLE_CATALOG[0];

    const routeTitles: Record<PageRoute, { en: string; ar: string }> = {
      home: {
        en: 'Drama Plus — Digital Short-Drama Distribution & Streaming Platform',
        ar: 'Drama Plus — دراما قصيرة استثنائية',
      },
      discover: {
        en: 'Discover Short Dramas | Drama Plus',
        ar: 'استكشف المسلسلات | Drama Plus',
      },
      details: {
        en: `${selectedSeries.title.en} — Series Dossier | Drama Plus`,
        ar: `${selectedSeries.title.ar} — ملف المسلسل | Drama Plus`,
      },
      watch: {
        en: `Watch ${selectedSeries.title.en} (Ep. ${activeEpisodeNumber}) | Drama Plus`,
        ar: `مشاهدة ${selectedSeries.title.ar} (الحلقة ${activeEpisodeNumber}) | Drama Plus`,
      },
      partnerships: {
        en: 'Licensing & Distribution Partnerships | Drama Plus',
        ar: 'بوابة الشركاء والإنتاج | Drama Plus',
      },
      about: {
        en: 'About Drama Plus — Kuwait City Short-Drama Network',
        ar: 'مميزات التطبيق وعن المنصة | Drama Plus',
      },
      contact: {
        en: 'Contact Licensing Desk (licensing@dramaplusapp.com) | Drama Plus',
        ar: 'تواصل معنا | Drama Plus',
      },
      legal: {
        en: 'Privacy Policy & Terms of Use | Drama Plus',
        ar: 'سياسة الخصوصية وشروط الاستخدام | Drama Plus',
      },
    };

    document.title = routeTitles[currentRoute][lang];
  }, [currentRoute, lang, selectedSeriesId, activeEpisodeNumber]);

  const scrollToTop = () => {
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const handleNavigate = (
    route: PageRoute,
    legalSection?: 'privacy' | 'terms'
  ) => {
    if (route === 'discover') {
      setDiscoverInitialGenre('all');
    }
    if (route === 'legal' && legalSection) {
      setLegalInitialSection(legalSection);
    }
    setIsMobilePreviewOpen(false);
    setCurrentRoute(route);
    scrollToTop();
  };

  const handleSelectSeries = (seriesId: string) => {
    setSelectedSeriesId(seriesId);
    setCurrentRoute('details');
    scrollToTop();
  };

  const handleWatchSeries = (seriesId: string, episodeNumber = 1) => {
    setSelectedSeriesId(seriesId);
    setActiveEpisodeNumber(episodeNumber);
    setCurrentRoute('watch');
    scrollToTop();
  };

  const handleNavigateDiscoverWithGenre = (genre: GenreKey) => {
    setDiscoverInitialGenre(genre);
    setCurrentRoute('discover');
    scrollToTop();
  };

  const toggleLanguage = () => {
    setLang((prev) => (prev === 'en' ? 'ar' : 'en'));
  };

  const activeSeries =
    SAMPLE_CATALOG.find((s) => s.id === selectedSeriesId) || SAMPLE_CATALOG[0];

  return (
    <div
      dir={lang === 'ar' ? 'rtl' : 'ltr'}
      className="min-h-screen flex flex-col bg-[#070506] text-[#F5F2F2]"
    >
      <TopBar
        lang={lang}
        currentRoute={currentRoute}
        onNavigate={handleNavigate}
        onToggleLanguage={toggleLanguage}
        onRequestAppDownload={() => setIsDownloadModalOpen(true)}
        onOpenMobilePreview={() => setIsMobilePreviewOpen(true)}
      />

      {/* Quick Bar to Trigger Full Mobile Header & Footer Preview on Desktop Viewports */}
      <div
        dir="rtl"
        className="bg-[#11060B] border-b border-[#280F18] px-4 py-2"
      >
        <div className="max-w-[1280px] mx-auto flex flex-wrap items-center justify-between gap-3 text-xs">
          <span className="text-[#C8CBD4]">
            Drama Plus — دراما قصيرة استثنائية (مدينة الكويت، الكويت ·{' '}
            <span dir="ltr" className="font-mono-tabular text-[#F87171]">
              https://dramaplusapp.com
            </span>
            )
          </span>
          <button
            type="button"
            onClick={() => setIsMobilePreviewOpen(true)}
            className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-[#240B14] hover:bg-[#35101D] border border-[#4A1728] text-[#F87171] font-semibold transition-colors cursor-pointer"
          >
            <Smartphone className="w-3.5 h-3.5" />
            <span>معاينة الهيدر والفوتر على شاشة الهاتف</span>
          </button>
        </div>
      </div>

      <main className="flex-1">
        {currentRoute === 'home' && (
          <HomePage
            lang={lang}
            catalog={SAMPLE_CATALOG}
            onSelectSeries={handleSelectSeries}
            onWatchSeries={handleWatchSeries}
            onNavigateDiscoverWithGenre={handleNavigateDiscoverWithGenre}
            onNavigate={handleNavigate}
          />
        )}

        {currentRoute === 'discover' && (
          <DiscoverPage
            key={discoverInitialGenre}
            lang={lang}
            catalog={SAMPLE_CATALOG}
            initialGenre={discoverInitialGenre}
            onSelectSeries={handleSelectSeries}
            onWatchSeries={handleWatchSeries}
          />
        )}

        {currentRoute === 'details' && (
          <DramaDetailsPage
            lang={lang}
            series={activeSeries}
            onWatchEpisode={handleWatchSeries}
            onNavigate={handleNavigate}
          />
        )}

        {currentRoute === 'watch' && (
          <WatchPage
            lang={lang}
            series={activeSeries}
            activeEpisodeNumber={activeEpisodeNumber}
            onSelectEpisode={(epNum) => setActiveEpisodeNumber(epNum)}
            onBackToDetails={handleSelectSeries}
            onNavigate={handleNavigate}
          />
        )}

        {currentRoute === 'partnerships' && (
          <PartnershipsPage lang={lang} onNavigate={handleNavigate} />
        )}

        {currentRoute === 'about' && (
          <AboutPage
            lang={lang}
            onNavigate={handleNavigate}
            onRequestAppDownload={() => setIsDownloadModalOpen(true)}
          />
        )}

        {currentRoute === 'contact' && <ContactPage lang={lang} />}

        {currentRoute === 'legal' && (
          <LegalPage lang={lang} initialSection={legalInitialSection} />
        )}
      </main>

      <Footer
        lang={lang}
        onNavigate={handleNavigate}
        onToggleLanguage={toggleLanguage}
        onRequestAppDownload={() => setIsDownloadModalOpen(true)}
      />

      {/* Official App Coming Soon Modal (No fake APK links) */}
      <AppComingSoonModal
        isOpen={isDownloadModalOpen}
        onClose={() => setIsDownloadModalOpen(false)}
      />

      {/* Full Mobile Viewport Header & Footer Preview Modal */}
      {isMobilePreviewOpen && (
        <div
          dir="rtl"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/85 backdrop-blur-xs p-4 overflow-y-auto"
          onClick={() => setIsMobilePreviewOpen(false)}
        >
          <div
            className="relative w-full max-w-[440px] my-auto space-y-3"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between bg-[#12070C] border border-[#34141F] rounded-2xl px-4 py-2.5">
              <span className="text-xs font-bold text-white flex items-center gap-2">
                <Smartphone className="w-4 h-4 text-[#E11D38]" />
                <span>معاينة الهيدر والفوتر على شاشة الهاتف</span>
              </span>
              <button
                type="button"
                onClick={() => setIsMobilePreviewOpen(false)}
                className="w-8 h-8 rounded-xl bg-[#1D0D14] text-[#C8CBD4] hover:text-white flex items-center justify-center cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="max-h-[82vh] overflow-y-auto rounded-3xl">
              <MobileReferencePreviewCard
                onNavigate={handleNavigate}
                onRequestAppDownload={() => {
                  setIsMobilePreviewOpen(false);
                  setIsDownloadModalOpen(true);
                }}
              />
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
