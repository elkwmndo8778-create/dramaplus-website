/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import { lazy, Suspense, useEffect, useState } from 'react';
import { Smartphone, X } from 'lucide-react';
import { GenreKey, Language, PageRoute } from './types/drama';
import { SAMPLE_CATALOG } from './data/catalog';
import { UI_TEXT } from './data/translations';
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

const AdminPortalPage = lazy(() => import('./pages/AdminPortalPage'));

const LANG_STORAGE_KEY = 'drama_plus_lang';
const ROUTE_STORAGE_KEY = 'drama_plus_route';
const SERIES_STORAGE_KEY = 'drama_plus_series_id';
const EPISODE_STORAGE_KEY = 'drama_plus_episode_num';
const LEGAL_TAB_STORAGE_KEY = 'drama_plus_legal_tab';

// Strictly public routes only — 'admin' is NEVER read from or written to localStorage.
const PUBLIC_PERSISTABLE_ROUTES: Exclude<PageRoute, 'admin'>[] = [
  'home',
  'discover',
  'details',
  'watch',
  'partnerships',
  'about',
  'contact',
  'legal',
];

function getInitialLanguage(): Language {
  try {
    const saved = window.localStorage.getItem(LANG_STORAGE_KEY);
    if (saved === 'en' || saved === 'ar') {
      return saved;
    }
  } catch {
    // Ignore storage errors
  }
  return 'ar';
}

const PATH_TO_ROUTE: Record<string, PageRoute> = {
  '/': 'home',
  '/home': 'home',
  '/discover': 'discover',
  '/details': 'details',
  '/watch': 'watch',
  '/partnerships': 'partnerships',
  '/about': 'about',
  '/features': 'about',
  '/contact': 'contact',
  '/legal': 'legal',
  '/privacy': 'legal',
  '/terms': 'legal',
  '/admin': 'admin',
};

const ROUTE_TO_PATH: Record<PageRoute, string> = {
  home: '/',
  discover: '/discover',
  details: '/details',
  watch: '/watch',
  partnerships: '/partnerships',
  about: '/about',
  contact: '/contact',
  legal: '/legal',
  admin: '/admin',
};

function getInitialRoute(): PageRoute {
  try {
    const cleanPath =
      window.location.pathname.replace(/\/+$/, '').toLowerCase() || '/';
    if (cleanPath !== '/' && PATH_TO_ROUTE[cleanPath]) {
      return PATH_TO_ROUTE[cleanPath];
    }
    const saved = window.localStorage.getItem(ROUTE_STORAGE_KEY) as
      | Exclude<PageRoute, 'admin'>
      | null;
    if (saved && PUBLIC_PERSISTABLE_ROUTES.includes(saved)) {
      return saved;
    }
  } catch {
    // Ignore storage errors
  }
  return 'home';
}

function getInitialSeriesId(): string {
  try {
    const saved = window.localStorage.getItem(SERIES_STORAGE_KEY);
    if (saved && SAMPLE_CATALOG.some((s) => s.id === saved)) {
      return saved;
    }
  } catch {
    // Ignore storage errors
  }
  return SAMPLE_CATALOG[0].id;
}

function getInitialEpisodeNum(): number {
  try {
    const saved = Number(window.localStorage.getItem(EPISODE_STORAGE_KEY));
    if (!Number.isNaN(saved) && saved >= 1) {
      return saved;
    }
  } catch {
    // Ignore storage errors
  }
  return 1;
}

function getInitialLegalTab(): 'privacy' | 'terms' {
  try {
    const cleanPath =
      window.location.pathname.replace(/\/+$/, '').toLowerCase() || '/';
    if (cleanPath === '/terms') return 'terms';
    if (cleanPath === '/privacy') return 'privacy';
    const saved = window.localStorage.getItem(LEGAL_TAB_STORAGE_KEY);
    if (saved === 'privacy' || saved === 'terms') {
      return saved;
    }
  } catch {
    // Ignore storage errors
  }
  return 'privacy';
}

export default function App() {
  const [lang, setLang] = useState<Language>(getInitialLanguage);
  const [currentRoute, setCurrentRoute] =
    useState<PageRoute>(getInitialRoute);
  const [selectedSeriesId, setSelectedSeriesId] =
    useState<string>(getInitialSeriesId);
  const [activeEpisodeNumber, setActiveEpisodeNumber] =
    useState<number>(getInitialEpisodeNum);
  const [discoverInitialGenre, setDiscoverInitialGenre] =
    useState<GenreKey>('all');
  const [legalInitialSection, setLegalInitialSection] = useState<
    'privacy' | 'terms'
  >(getInitialLegalTab);
  const [isDownloadModalOpen, setIsDownloadModalOpen] =
    useState<boolean>(false);
  const [isMobilePreviewOpen, setIsMobilePreviewOpen] =
    useState<boolean>(false);

  // Synchronize HTML dir ("rtl" / "ltr"), lang attributes, and localStorage persistence
  useEffect(() => {
    const htmlEl = document.documentElement;
    htmlEl.lang = lang;
    htmlEl.dir = lang === 'ar' ? 'rtl' : 'ltr';
    try {
      window.localStorage.setItem(LANG_STORAGE_KEY, lang);
    } catch {
      // Ignore storage errors
    }
  }, [lang]);

  // Persist public route, series, episode, legal tab, and sync URL path across page refreshes.
  // Admin route is explicitly excluded from localStorage persistence.
  useEffect(() => {
    try {
      if (currentRoute !== 'admin') {
        window.localStorage.setItem(ROUTE_STORAGE_KEY, currentRoute);
      }
      window.localStorage.setItem(SERIES_STORAGE_KEY, selectedSeriesId);
      window.localStorage.setItem(
        EPISODE_STORAGE_KEY,
        String(activeEpisodeNumber)
      );
      window.localStorage.setItem(LEGAL_TAB_STORAGE_KEY, legalInitialSection);
      const targetPath = ROUTE_TO_PATH[currentRoute] || '/';
      if (window.location.pathname !== targetPath) {
        window.history.replaceState({ route: currentRoute }, '', targetPath);
      }
    } catch {
      // Ignore storage/history errors
    }
  }, [
    currentRoute,
    selectedSeriesId,
    activeEpisodeNumber,
    legalInitialSection,
  ]);

  // Handle browser back/forward navigation on internal paths
  useEffect(() => {
    const onPopState = () => {
      const cleanPath =
        window.location.pathname.replace(/\/+$/, '').toLowerCase() || '/';
      const matched = PATH_TO_ROUTE[cleanPath];
      if (matched) {
        setCurrentRoute(matched);
      }
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  // Synchronize document title per route and language
  useEffect(() => {
    const selectedSeries =
      SAMPLE_CATALOG.find((s) => s.id === selectedSeriesId) ||
      SAMPLE_CATALOG[0];

    const routeTitles: Record<PageRoute, { en: string; ar: string }> = {
      home: {
        en: 'Drama Plus — Exceptional Short Drama',
        ar: 'Drama Plus — دراما قصيرة استثنائية',
      },
      discover: {
        en: 'Discover Series | Drama Plus',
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
        en: 'Partners & Production | Drama Plus',
        ar: 'بوابة الشركاء والإنتاج | Drama Plus',
      },
      about: {
        en: 'App Features & About | Drama Plus',
        ar: 'مميزات التطبيق وعن المنصة | Drama Plus',
      },
      contact: {
        en: 'Contact Licensing Desk | Drama Plus',
        ar: 'تواصل معنا | Drama Plus',
      },
      legal: {
        en: 'Privacy Policy & Terms of Service | Drama Plus',
        ar: 'سياسة الخصوصية وشروط الاستخدام | Drama Plus',
      },
      admin: {
        en: 'Admin Portal | Drama Plus',
        ar: 'بوابة الإدارة | Drama Plus',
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
  const t = UI_TEXT[lang];
  const isAr = lang === 'ar';

  return (
    <div
      dir={isAr ? 'rtl' : 'ltr'}
      className="min-h-screen w-full max-w-full overflow-x-hidden flex flex-col bg-[#070506] text-[#F5F2F2]"
    >
      <TopBar
        lang={lang}
        currentRoute={currentRoute}
        onNavigate={handleNavigate}
        onToggleLanguage={toggleLanguage}
        onRequestAppDownload={() => setIsDownloadModalOpen(true)}
        onOpenMobilePreview={() => setIsMobilePreviewOpen(true)}
      />

      {/* Sub-Header Utility Bar: Explicit Demo Disclaimer + Mobile Language Toggle + Mobile Preview Trigger */}
      <div
        dir={isAr ? 'rtl' : 'ltr'}
        className="w-full bg-[#11060B] border-b border-[#280F18] px-3 sm:px-6 py-2.5"
      >
        <div className="max-w-[1280px] mx-auto flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 text-xs">
          <p className="text-[#D4C5C7] leading-relaxed">
            {t.demoBanner}
          </p>
          <div className="flex flex-wrap items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={toggleLanguage}
              className="md:hidden inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-[#181218] hover:bg-[#241A24] border border-[#342634] text-white font-semibold transition-colors cursor-pointer"
            >
              <span>{t.nav.switchLang}</span>
            </button>
            <button
              type="button"
              onClick={() => setIsMobilePreviewOpen(true)}
              className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-[#240B14] hover:bg-[#35101D] border border-[#4A1728] text-[#F87171] font-semibold transition-colors cursor-pointer"
            >
              <Smartphone className="w-3.5 h-3.5 shrink-0" />
              <span>{t.nav.mobilePreviewBtn}</span>
            </button>
          </div>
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

        {currentRoute === 'admin' && (
          <Suspense
            fallback={
              <div className="max-w-[540px] mx-auto px-4 py-20 text-center text-sm text-[#9E888C]">
                {isAr ? 'جاري تحميل بوابة الإدارة...' : 'Loading Admin Portal...'}
              </div>
            }
          >
            <AdminPortalPage
              lang={lang}
              onBackToSite={() => handleNavigate('home')}
            />
          </Suspense>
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
        lang={lang}
        isOpen={isDownloadModalOpen}
        onClose={() => setIsDownloadModalOpen(false)}
      />

      {/* Full Mobile Viewport Header & Footer Preview Modal */}
      {isMobilePreviewOpen && (
        <div
          dir={isAr ? 'rtl' : 'ltr'}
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
                <span>{t.modal.mobilePreviewHeader}</span>
              </span>
              <button
                type="button"
                onClick={() => setIsMobilePreviewOpen(false)}
                aria-label={t.modal.closeLabel}
                className="w-8 h-8 rounded-xl bg-[#1D0D14] text-[#C8CBD4] hover:text-white flex items-center justify-center cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="max-h-[82vh] overflow-y-auto rounded-3xl">
              <MobileReferencePreviewCard
                lang={lang}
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
