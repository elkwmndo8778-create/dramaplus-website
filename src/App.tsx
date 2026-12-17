/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import { lazy, Suspense, useEffect, useState } from 'react';
import { Smartphone, X } from 'lucide-react';
import { GenreKey, Language, PageRoute } from './types/drama';
import { loadPublicCatalog } from './services/publicCatalogService';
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
import { AdminPortalErrorBoundary } from './components/AdminPortalErrorBoundary';
import {
  buildSyncedRouteUrl,
  resolveExplicitRouteFromLocation,
  resolveInitialRoute,
} from './utils/routeResolver';

const AdminPortalPage = lazy(() => import('./pages/AdminPortalPage'));

const LANG_STORAGE_KEY = 'drama_plus_lang';
const ROUTE_STORAGE_KEY = 'drama_plus_route';
const SERIES_STORAGE_KEY = 'drama_plus_series_id';
const EPISODE_STORAGE_KEY = 'drama_plus_episode_num';
const LEGAL_TAB_STORAGE_KEY = 'drama_plus_legal_tab';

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

function getInitialRoute(): PageRoute {
  let saved: string | null = null;
  try {
    saved = window.localStorage.getItem(ROUTE_STORAGE_KEY);
  } catch {
    // Ignore storage errors (e.g. restricted Preview iframe storage)
  }

  try {
    return resolveInitialRoute(window.location, saved);
  } catch {
    return 'home';
  }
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
  const [selectedSeriesId, setSelectedSeriesId] = useState<string>('');
  const [publicCatalog, setPublicCatalog] = useState<import('./types/drama').DramaSeries[]>([]);
  const [catalogStatus, setCatalogStatus] = useState<'loading' | 'loaded' | 'error'>('loading');
  const [catalogError, setCatalogError] = useState<string>('');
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

  useEffect(() => {
    let active = true;
    loadPublicCatalog().then((result) => {
      if (!active) return;
      if (result.status === 'loaded') {
        setPublicCatalog(result.catalog);
        setCatalogStatus('loaded');
        setCatalogError('');
      } else {
        setPublicCatalog([]);
        setCatalogStatus('error');
        setCatalogError(result.message);
      }
    }).catch((error) => {
      if (!active) return;
      setPublicCatalog([]);
      setCatalogStatus('error');
      setCatalogError(error instanceof Error ? error.message : 'Catalog read failed');
    });
    return () => { active = false; };
  }, []);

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
    } catch {
      // Ignore storage errors (e.g. restricted Preview iframe storage)
    }

    try {
      const targetUrl = buildSyncedRouteUrl(currentRoute, window.location);
      const currentUrl = `${window.location.pathname}${window.location.search}${window.location.hash}`;
      if (currentUrl !== targetUrl) {
        window.history.replaceState({ route: currentRoute }, '', targetUrl);
      }
    } catch {
      // Ignore history API restrictions in sandboxed iframes
    }
  }, [
    currentRoute,
    selectedSeriesId,
    activeEpisodeNumber,
    legalInitialSection,
  ]);

  // Handle browser back/forward navigation and hash route changes (e.g. #/admin in Preview)
  useEffect(() => {
    const syncFromLocation = () => {
      const matched = resolveExplicitRouteFromLocation(window.location);
      if (matched) {
        setCurrentRoute(matched);
      } else if (
        window.location.pathname === '/' &&
        !window.location.hash
      ) {
        setCurrentRoute('home');
      }
    };
    window.addEventListener('popstate', syncFromLocation);
    window.addEventListener('hashchange', syncFromLocation);
    return () => {
      window.removeEventListener('popstate', syncFromLocation);
      window.removeEventListener('hashchange', syncFromLocation);
    };
  }, []);

  // Synchronize document title per route and language
  useEffect(() => {
    const selectedSeries = publicCatalog.find((s) => s.id === selectedSeriesId);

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
  }, [currentRoute, lang, selectedSeriesId, activeEpisodeNumber, publicCatalog]);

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

  const activeSeries = publicCatalog.find((s) => s.id === selectedSeriesId);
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
            {catalogStatus === 'loading'
              ? (isAr ? 'جاري تحميل مكتبة المحتوى المنشور...' : 'Loading published catalog...')
              : catalogStatus === 'error'
                ? (isAr ? 'تعذر تحميل المحتوى المنشور من الخادم.' : 'Published catalog is currently unavailable.')
                : (isAr ? `المحتوى المنشور: ${publicCatalog.length} مسلسل` : `${publicCatalog.length} published series`)}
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
        {catalogStatus === 'loading' && (currentRoute === 'home' || currentRoute === 'discover' || currentRoute === 'details' || currentRoute === 'watch') && (
          <div className="max-w-[1280px] mx-auto px-4 py-24 text-center text-sm text-[#B8A6A9]">{isAr ? 'جاري تحميل المحتوى المنشور...' : 'Loading published content...'}</div>
        )}
        {catalogStatus === 'error' && (currentRoute === 'home' || currentRoute === 'discover' || currentRoute === 'details' || currentRoute === 'watch') && (
          <div role="alert" className="max-w-[760px] mx-auto px-4 py-24 text-center space-y-3">
            <h1 className="font-display text-2xl text-white">{isAr ? 'المكتبة غير متاحة حالياً' : 'Catalog temporarily unavailable'}</h1>
            <p className="text-sm text-[#B8A6A9]">{isAr ? 'لم نتمكن من قراءة المحتوى المنشور من الخادم. لن نعرض بيانات تجريبية بدلاً منه.' : 'Published content could not be loaded. Demo content is not shown as a fallback.'}</p>
            <button type="button" onClick={() => window.location.reload()} className="px-4 py-2 rounded bg-[#C81E32] text-white text-sm">{isAr ? 'إعادة المحاولة' : 'Retry'}</button>
          </div>
        )}
        {catalogStatus === 'loaded' && publicCatalog.length === 0 && (currentRoute === 'home' || currentRoute === 'discover' || currentRoute === 'details' || currentRoute === 'watch') && (
          <div className="max-w-[760px] mx-auto px-4 py-24 text-center space-y-3">
            <h1 className="font-display text-2xl text-white">{isAr ? 'لا توجد مسلسلات منشورة حالياً' : 'No published series yet'}</h1>
            <p className="text-sm text-[#B8A6A9]">{isAr ? 'ستظهر الأعمال هنا بعد استكمال بياناتها وحقوقها ونشرها من لوحة الإدارة.' : 'Titles will appear here after their metadata and rights are verified and they are published from Admin.'}</p>
          </div>
        )}
        {catalogStatus === 'loaded' && publicCatalog.length > 0 && currentRoute === 'home' && (
          <HomePage
            lang={lang}
            catalog={publicCatalog}
            onSelectSeries={handleSelectSeries}
            onWatchSeries={handleWatchSeries}
            onNavigateDiscoverWithGenre={handleNavigateDiscoverWithGenre}
            onNavigate={handleNavigate}
          />
        )}

        {catalogStatus === 'loaded' && publicCatalog.length > 0 && currentRoute === 'discover' && (
          <DiscoverPage
            key={discoverInitialGenre}
            lang={lang}
            catalog={publicCatalog}
            initialGenre={discoverInitialGenre}
            onSelectSeries={handleSelectSeries}
            onWatchSeries={handleWatchSeries}
          />
        )}

        {catalogStatus === 'loaded' && activeSeries && currentRoute === 'details' && (
          <DramaDetailsPage
            lang={lang}
            series={activeSeries}
            onWatchEpisode={handleWatchSeries}
            onNavigate={handleNavigate}
          />
        )}

        {catalogStatus === 'loaded' && activeSeries && currentRoute === 'watch' && (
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
          <AdminPortalErrorBoundary
            lang={lang}
            onBackToSite={() => handleNavigate('home')}
          >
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
          </AdminPortalErrorBoundary>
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
