import { collection, getDocsFromServer, query, where } from 'firebase/firestore';
import { getFirebaseClient } from '../lib/firebaseClient';
import { AdminCatalogEpisodeRecord, AdminCatalogSeriesRecord } from '../types/adminCatalog';
import { DramaSeries, Episode, GenreKey } from '../types/drama';
import {
  filterPublicCatalogSeries,
  isLegacyDemoEpisode,
  parseAdminEpisodeDocument,
  parseAdminSeriesDocument,
} from './adminCatalogService';

export type PublicCatalogResult =
  | { status: 'loaded'; catalog: DramaSeries[] }
  | { status: 'error'; code: 'FIREBASE_NOT_CONFIGURED' | 'PUBLIC_CATALOG_READ_FAILED'; message: string };

const GENRE_MAP: Record<string, Exclude<GenreKey, 'all'>> = {
  drama: 'family_dynasty',
  action: 'thriller',
  romance: 'family_dynasty',
  comedy: 'heritage_drama',
  thriller: 'thriller',
};

const CATEGORY_LABELS: Record<string, { en: string; ar: string }> = {
  drama: { en: 'Drama', ar: 'دراما' },
  action: { en: 'Action', ar: 'أكشن' },
  romance: { en: 'Romance', ar: 'رومانسي' },
  comedy: { en: 'Comedy', ar: 'كوميديا' },
  thriller: { en: 'Thriller', ar: 'تشويق' },
};

function bilingual(value: unknown): { en: string; ar: string } {
  if (typeof value === 'string') return { en: value.trim(), ar: value.trim() };
  if (value && typeof value === 'object') {
    const item = value as Record<string, unknown>;
    const en = typeof item.en === 'string' ? item.en.trim() : '';
    const ar = typeof item.ar === 'string' ? item.ar.trim() : '';
    return { en, ar };
  }
  return { en: '', ar: '' };
}

function trustedVideoUrl(value: string): boolean {
  if (value.length < 24 || value.length > 2048 || /\.\.|\\|@/.test(value)) return false;
  return /^https:\/\/(?:[a-zA-Z0-9-]+\.)?res\.cloudinary\.com\/[a-zA-Z0-9_-]+\/video\/upload\/[^?#\s]+\.(?:mp4|m3u8|mpd|webm)(?:\?[a-zA-Z0-9_=&%-]*)?$/i.test(value)
    || /^https:\/\/(?:firebasestorage\.googleapis\.com\/v0\/b\/|storage\.googleapis\.com\/)[^?#\s]+\.(?:mp4|m3u8|mpd|webm)(?:\?[a-zA-Z0-9_=&%.-]*)?$/i.test(value);
}

function mapEpisode(ep: AdminCatalogEpisodeRecord): Episode | null {
  if (!ep.isPublished || ep.seriesIsPublished !== true || !trustedVideoUrl(ep.videoUrl) ||
      ep.episodeNumber < 1 || ep.durationSeconds < 1 || !ep.title.trim()) return null;
  const title = bilingual(ep.title);
  const synopsis = bilingual(ep.synopsis);
  const durationSeconds = ep.durationSeconds;
  const mins = Math.floor(durationSeconds / 60);
  const secs = durationSeconds % 60;
  return {
    id: ep.episodeId,
    number: ep.episodeNumber,
    title,
    synopsis,
    durationSeconds,
    durationFormatted: `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`,
    sceneLocation: { en: '', ar: '' },
    lightingMood: 'obsidian',
    subtitles: [],
    videoUrl: ep.videoUrl,
  };
}

function mapSeries(series: AdminCatalogSeriesRecord): DramaSeries | null {
  const category = GENRE_MAP[series.category];
  const title = bilingual(series.title);
  const synopsis = bilingual(series.description);
  if (!category || !title.en || !synopsis.en || series.releaseYear === null || !/^https:\/\//i.test(series.coverImageUrl)) return null;
  const episodes = series.episodes
    .filter((ep) => !ep.isLegacyDemo && !isLegacyDemoEpisode(ep.id, series.id))
    .map(mapEpisode)
    .filter((ep): ep is Episode => ep !== null)
    .sort((a, b) => a.number - b.number);
  if (episodes.length < 1 || episodes.length !== series.publishedToAudienceEpisodesCount) return null;
  const licenseLabel = series.licenseType === 'original'
    ? { en: 'Original Production', ar: 'إنتاج أصلي' }
    : series.isExclusive
      ? { en: 'Exclusive License', ar: 'ترخيص حصري' }
      : { en: 'Non-Exclusive License', ar: 'ترخيص غير حصري' };
  const categoryLabel = CATEGORY_LABELS[series.category];
  const cast = series.cast.map((name) => bilingual(name)).filter((item) => item.en || item.ar);
  const backdrop = series.coverImageUrl;
  return {
    id: series.id,
    slug: series.id,
    title,
    tagline: bilingual(series.tagline),
    synopsis,
    posterUrl: series.coverImageUrl,
    backdropUrl: backdrop,
    releaseYear: series.releaseYear,
    genreKey: category,
    genreLabel: categoryLabel,
    licensingKey: series.isExclusive ? 'exclusive' : 'revenue_share',
    licensingLabel: licenseLabel,
    originLocation: { en: '', ar: '' },
    productionStudio: { en: '', ar: '' },
    director: bilingual(series.director),
    cast,
    audioLanguages: { en: '', ar: '' },
    subtitleLanguages: { en: '', ar: '' },
    maturityRating: series.ageRating || '',
    totalEpisodes: episodes.length,
    avgEpisodeDuration: { en: '', ar: '' },
    aspectRatioFormat: '9:16 Vertical & 16:9 Cinema',
    isFeatured: series.isFeatured,
    isLatest: true,
    accentHex: '#C81E32',
    episodes,
  };
}

/** Public, read-only catalog. No local/demo fallback is ever returned on failure. */
export async function loadPublicCatalog(): Promise<PublicCatalogResult> {
  const client = getFirebaseClient();
  if (!client.configured || !client.db) {
    return { status: 'error', code: 'FIREBASE_NOT_CONFIGURED', message: 'Firebase is not configured.' };
  }
  try {
    const db = client.db;
    const seriesQuery = query(
      collection(db, 'series'),
      where('publicCatalogEligible', '==', true),
      where('isPublished', '==', true),
      where('publicationStatus', '==', 'published'),
      where('rightsExpireAtEpochMs', '>', Date.now())
    );
    const seriesSnap = await getDocsFromServer(seriesQuery);
    const rawSeries = seriesSnap.docs.map((item) => ({
      id: item.id,
      data: item.data() as Record<string, unknown>,
    }));
    const parsed = await Promise.all(rawSeries.map(async (raw) => {
      const episodesQuery = query(
        collection(db, 'series', raw.id, 'episodes'),
        where('isPublished', '==', true),
        where('seriesIsPublished', '==', true)
      );
      const episodesSnap = await getDocsFromServer(episodesQuery);
      const episodesRaw = episodesSnap.docs.map((item) => ({ id: item.id, data: item.data() as Record<string, unknown> }));
      const episodes = episodesRaw.map((item) => parseAdminEpisodeDocument(raw.id, item.id, item.data));
      return parseAdminSeriesDocument(raw.id, raw.data, episodes, null, { status: 'missing' });
    }));
    const eligible = filterPublicCatalogSeries(parsed).filter((series) =>
      !series.isLegacyDemo &&
      series.episodesLoadError === null &&
      series.episodes.filter((ep) => ep.isPublished).length === series.publishedToAudienceEpisodesCount &&
      series.episodes.filter((ep) => ep.isPublished).every((ep) => ep.seriesIsPublished && trustedVideoUrl(ep.videoUrl))
    );
    return { status: 'loaded', catalog: eligible.map(mapSeries).filter((item): item is DramaSeries => item !== null) };
  } catch (error) {
    return {
      status: 'error',
      code: 'PUBLIC_CATALOG_READ_FAILED',
      message: error instanceof Error ? error.message : 'Public catalog could not be loaded.',
    };
  }
}
