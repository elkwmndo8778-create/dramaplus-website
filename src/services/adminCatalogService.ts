import {
  Firestore,
  collection,
  doc,
  getDocFromServer,
  getDocsFromServer,
} from 'firebase/firestore';
import { getFirebaseClient } from '../lib/firebaseClient';
import { VerifiedAdminProfile } from '../types/adminAuth';
import {
  AdminCatalogEpisodeRecord,
  AdminCatalogLoadOutcome,
  AdminCatalogSeriesRecord,
  AdminSeriesPublicationStatus,
  AdminSeriesRightsLoadState,
  AdminSeriesRightsRecord,
  EpisodeLockMetadataStatus,
} from '../types/adminCatalog';

export const LEGACY_DEMO_SERIES_ID = 'series_crimson_shadow';
export const LEGACY_DEMO_SERIES_TIMESTAMP_MS = 1794685463901;
export const LEGACY_DEMO_EPISODE_ID = 'series_crimson_shadow_ep_5_3846';

const ALLOWED_PUBLICATION_STATUSES = new Set<
  Exclude<AdminSeriesPublicationStatus, 'unknown'>
>(['draft', 'publishing', 'published', 'unpublishing']);

/**
 * Keys strictly required on every valid `/series/{seriesId}` document (including new `draft` docs)
 * per `firestore.rules` (`isValidSeriesCoreFields` + `isValidSeriesStatusAndCounters` + `allow create`).
 */
export const REQUIRED_DRAFT_SERIES_KEYS = [
  'seriesId',
  'title',
  'description',
  'category',
  'isFeatured',
  'isExclusive',
  'isPublished',
  'publicationStatus',
  'totalEpisodesCount',
  'publishedEpisodesCount',
  'publishedToAudienceEpisodesCount',
  'updatedAtEpochMs',
] as const;

/**
 * Additional keys strictly required while a series is in `publishing` state
 * per `isSeriesRightsReadyForPublish` in `firestore.rules`.
 */
export const REQUIRED_PUBLISHING_SERIES_KEYS = [
  'rightsHolder',
  'licenseType',
] as const;

/**
 * Additional keys strictly required when `publicationStatus === 'published'`
 * per `isValidSeriesStatusAndCounters` + `isSeriesRightsReadyForPublish` + `isPublishedSeries`.
 */
export const REQUIRED_PUBLISHED_SERIES_KEYS = [
  'publicCatalogEligible',
  'rightsExpireAtEpochMs',
  'rightsHolder',
  'licenseType',
] as const;

/**
 * Optional descriptive and publishing-lifecycle keys permitted by `isValidSeriesAllowedKeys`,
 * NOT required on initial `draft` creation (never flagged as missing on valid draft documents).
 */
export const OPTIONAL_SERIES_LIFECYCLE_KEYS = [
  'tagline',
  'secondaryCategory',
  'coverKey',
  'coverImageUrl',
  'rating',
  'releaseYear',
  'cast',
  'director',
  'ageRating',
  'viewsCount',
  'viewsCountLabel',
  'lastMutatedEpisodeId',
  'lastPublishedBatchIndex',
  'totalPublishBatches',
  'updatedByUid',
] as const;

export type AdminCatalogEmptyStateKind =
  | 'database_empty'
  | 'filter_empty'
  | 'has_items';

/**
 * Distinguishes an empty Firestore collection (`totalSeries === 0`) from an active filter
 * returning zero matches (`totalSeries > 0 && filteredCount === 0`).
 */
export function resolveAdminCatalogEmptyState(
  totalSeries: number,
  filteredCount: number
): AdminCatalogEmptyStateKind {
  if (totalSeries <= 0) {
    return 'database_empty';
  }
  if (filteredCount <= 0) {
    return 'filter_empty';
  }
  return 'has_items';
}

const MAX_EPISODE_UNLOCK_COST_POINTS = 10_000;
const DEFAULT_CATALOG_READ_TIMEOUT_MS = 12_000;

export interface RawFirestoreDocItem {
  id: string;
  data: Record<string, unknown>;
}

export interface RawFirestoreSingleDoc {
  exists: boolean;
  data: Record<string, unknown> | undefined;
}

/**
 * Strictly READ-ONLY catalog reader contract.
 * Intentionally exposes NO write, update, delete, or batch methods.
 */
export interface AdminCatalogReader {
  listSeries(): Promise<RawFirestoreDocItem[]>;
  listEpisodes(seriesId: string): Promise<RawFirestoreDocItem[]>;
  getSeriesRights(seriesId: string): Promise<RawFirestoreSingleDoc>;
}

class CatalogReadTimeoutError extends Error {
  readonly code = 'catalog-read-timeout';
  constructor(path: string, timeoutMs: number) {
    super(`Server read timed out after ${timeoutMs}ms for ${path}`);
    this.name = 'CatalogReadTimeoutError';
  }
}

function readTrimmedString(value: unknown): string {
  return typeof value === 'string' ? value.trim() : '';
}

function readOptionalTrimmedString(value: unknown): string | null {
  if (typeof value !== 'string') {
    return null;
  }
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : null;
}

function readExactInt(value: unknown): number | null {
  if (typeof value === 'number' && Number.isFinite(value) && Number.isInteger(value)) {
    return value;
  }
  return null;
}

function readFiniteNumber(value: unknown): number | null {
  if (typeof value === 'number' && Number.isFinite(value)) {
    return value;
  }
  return null;
}

function extractErrorCode(err: unknown): string {
  if (err && typeof err === 'object' && 'code' in err) {
    const code = (err as { code?: unknown }).code;
    if (typeof code === 'string') {
      return code.trim().toLowerCase();
    }
  }
  return '';
}

function extractErrorMessage(err: unknown): string {
  if (err instanceof Error && err.message) {
    return err.message;
  }
  return 'Unknown Firestore read error';
}

function withReadTimeout<T>(
  promise: Promise<T>,
  path: string,
  timeoutMs: number
): Promise<T> {
  let timerId: ReturnType<typeof setTimeout> | undefined;
  return Promise.race([
    promise,
    new Promise<never>((_, reject) => {
      timerId = setTimeout(() => {
        reject(new CatalogReadTimeoutError(path, timeoutMs));
      }, timeoutMs);
    }),
  ]).finally(() => {
    if (timerId !== undefined) {
      clearTimeout(timerId);
    }
  });
}

/**
 * Identifies Legacy / Demo series (`series_crimson_shadow`).
 * Used to badge the record in Admin Catalog (never excluded, never deleted)
 * and to strictly exclude it from any Public Catalog exposure.
 */
export function isLegacyDemoSeries(
  seriesId: string,
  fields?: Record<string, unknown>
): boolean {
  const cleanId = seriesId.trim();
  const fieldSeriesId = readTrimmedString(fields?.seriesId);
  return cleanId === LEGACY_DEMO_SERIES_ID || fieldSeriesId === LEGACY_DEMO_SERIES_ID;
}

export function isLegacyDemoSeriesTimestampMatch(
  seriesId: string,
  fields?: Record<string, unknown>
): boolean {
  return (
    isLegacyDemoSeries(seriesId, fields) &&
    readExactInt(fields?.updatedAtEpochMs) === LEGACY_DEMO_SERIES_TIMESTAMP_MS
  );
}

/**
 * Identifies Legacy / Demo episodes (`series_crimson_shadow_ep_5_3846` or any episode
 * belonging to `series_crimson_shadow`).
 */
export function isLegacyDemoEpisode(
  episodeId: string,
  seriesId: string,
  fields?: Record<string, unknown>
): boolean {
  const cleanEpId = episodeId.trim();
  const fieldEpId = readTrimmedString(fields?.episodeId);
  return (
    cleanEpId === LEGACY_DEMO_EPISODE_ID ||
    fieldEpId === LEGACY_DEMO_EPISODE_ID ||
    isLegacyDemoSeries(seriesId, fields)
  );
}

/**
 * Public Catalog Guard:
 * Strictly hides Legacy / Demo series (`series_crimson_shadow`) and enforces
 * server-aligned publication + rights expiration criteria for public viewers.
 */
export function isSeriesAllowedInPublicCatalog(
  series: Pick<
    AdminCatalogSeriesRecord,
    | 'id'
    | 'seriesId'
    | 'isLegacyDemo'
    | 'isPublished'
    | 'publicCatalogEligible'
    | 'publicationStatus'
    | 'rightsExpireAtEpochMs'
    | 'publishedEpisodesCount'
    | 'publishedToAudienceEpisodesCount'
  >,
  nowEpochMs = Date.now()
): boolean {
  if (
    series.isLegacyDemo ||
    isLegacyDemoSeries(series.id) ||
    isLegacyDemoSeries(series.seriesId)
  ) {
    return false;
  }

  return (
    series.isPublished === true &&
    series.publicCatalogEligible === true &&
    series.publicationStatus === 'published' &&
    series.rightsExpireAtEpochMs > nowEpochMs &&
    series.publishedEpisodesCount >= 1 &&
    series.publishedToAudienceEpisodesCount === series.publishedEpisodesCount
  );
}

export function filterPublicCatalogSeries<
  T extends Pick<
    AdminCatalogSeriesRecord,
    | 'id'
    | 'seriesId'
    | 'isLegacyDemo'
    | 'isPublished'
    | 'publicCatalogEligible'
    | 'publicationStatus'
    | 'rightsExpireAtEpochMs'
    | 'publishedEpisodesCount'
    | 'publishedToAudienceEpisodesCount'
  >,
>(seriesList: readonly T[], nowEpochMs = Date.now()): T[] {
  return seriesList.filter((item) => isSeriesAllowedInPublicCatalog(item, nowEpochMs));
}

/**
 * Fail-Closed episode lock metadata parser aligned with Android
 * `parseEpisodeLockMetadataFromFirestoreFields` and `firestore.rules` watch_history rules:
 * - Free: `isLockedByDefault === false && unlockCostCoins === 0`
 * - Locked: `isLockedByDefault === true && unlockCostCoins in 1..10000`
 * - Any missing, non-boolean, non-integer, or contradictory state -> INVALID_OR_MISSING_LOCK_METADATA
 */
export function parseEpisodeLockMetadata(
  fields: Record<string, unknown> | undefined
): {
  isLockedByDefault: boolean;
  unlockCostCoins: number;
  status: EpisodeLockMetadataStatus;
} {
  if (!fields || !Object.prototype.hasOwnProperty.call(fields, 'isLockedByDefault')) {
    return {
      isLockedByDefault: true,
      unlockCostCoins: 0,
      status: 'INVALID_OR_MISSING_LOCK_METADATA',
    };
  }

  const rawLocked = fields.isLockedByDefault;
  if (typeof rawLocked !== 'boolean') {
    return {
      isLockedByDefault: true,
      unlockCostCoins: 0,
      status: 'INVALID_OR_MISSING_LOCK_METADATA',
    };
  }

  const hasCostKey = Object.prototype.hasOwnProperty.call(fields, 'unlockCostCoins');
  const rawCost = hasCostKey ? fields.unlockCostCoins : undefined;
  const parsedCost = rawCost !== undefined && rawCost !== null ? readExactInt(rawCost) : null;

  if (!rawLocked) {
    if (hasCostKey && (rawCost === null || parsedCost === null || parsedCost !== 0)) {
      return {
        isLockedByDefault: true,
        unlockCostCoins: 0,
        status: 'INVALID_OR_MISSING_LOCK_METADATA',
      };
    }
    return {
      isLockedByDefault: false,
      unlockCostCoins: 0,
      status: 'EXPLICIT_UNLOCKED',
    };
  }

  if (
    !hasCostKey ||
    rawCost === null ||
    parsedCost === null ||
    parsedCost < 1 ||
    parsedCost > MAX_EPISODE_UNLOCK_COST_POINTS
  ) {
    return {
      isLockedByDefault: true,
      unlockCostCoins: 0,
      status: 'INVALID_OR_MISSING_LOCK_METADATA',
    };
  }

  return {
    isLockedByDefault: true,
    unlockCostCoins: parsedCost,
    status: 'EXPLICIT_LOCKED',
  };
}

export function parseAdminEpisodeDocument(
  seriesId: string,
  docId: string,
  data: Record<string, unknown>
): AdminCatalogEpisodeRecord {
  const episodeId = readTrimmedString(data.episodeId) || docId.trim();
  const episodeNumber = readExactInt(data.episodeNumber) ?? 0;
  const title = readTrimmedString(data.title) || `الحلقة ${episodeNumber || '?'}`;
  const synopsis = readTrimmedString(data.synopsis);
  const durationLabel = readTrimmedString(data.durationLabel) || '—';
  const durationSeconds = readExactInt(data.durationSeconds) ?? 0;
  const videoUrl = readTrimmedString(data.videoUrl);
  const isPublished = data.isPublished === true;
  const seriesIsPublished = data.seriesIsPublished === true;
  const lockInfo = parseEpisodeLockMetadata(data);
  const updatedAtEpochMs = readExactInt(data.updatedAtEpochMs) ?? 0;
  const updatedByUid = readOptionalTrimmedString(data.updatedByUid);

  const schemaWarnings: string[] = [];
  if (lockInfo.status === 'INVALID_OR_MISSING_LOCK_METADATA') {
    schemaWarnings.push('INVALID_OR_MISSING_LOCK_METADATA');
  }
  if (seriesIsPublished && !isPublished) {
    schemaWarnings.push('SERIES_PUBLISHED_WITHOUT_EPISODE_PUBLISHED');
  }

  return {
    id: docId.trim(),
    episodeId,
    seriesId: readTrimmedString(data.seriesId) || seriesId.trim(),
    episodeNumber,
    title,
    synopsis,
    durationLabel,
    durationSeconds,
    videoUrl,
    isPublished,
    seriesIsPublished,
    isLockedByDefault: lockInfo.isLockedByDefault,
    unlockCostCoins: lockInfo.unlockCostCoins,
    lockMetadataStatus: lockInfo.status,
    updatedAtEpochMs,
    updatedByUid,
    isLegacyDemo: isLegacyDemoEpisode(docId, seriesId, data),
    schemaWarnings,
  };
}

export function parseAdminSeriesRightsDocument(
  seriesId: string,
  data: Record<string, unknown>
): AdminSeriesRightsRecord {
  return {
    seriesId: readTrimmedString(data.seriesId) || seriesId.trim(),
    rightsHolder: readTrimmedString(data.rightsHolder),
    licenseType: readTrimmedString(data.licenseType),
    contractReferenceNumber: readTrimmedString(data.contractReferenceNumber),
    contractSummaryAndTerms: readTrimmedString(data.contractSummaryAndTerms),
    authorizedRegions: readTrimmedString(data.authorizedRegions),
    licenseValidFromEpochMs: readExactInt(data.licenseValidFromEpochMs) ?? 0,
    licenseExpiresAtEpochMs:
      data.licenseExpiresAtEpochMs === null || data.licenseExpiresAtEpochMs === undefined
        ? null
        : readExactInt(data.licenseExpiresAtEpochMs),
    contractDocumentSha256: readOptionalTrimmedString(data.contractDocumentSha256),
    licensorContactEmail: readOptionalTrimmedString(data.licensorContactEmail),
    internalNotes: readOptionalTrimmedString(data.internalNotes),
    verifiedByUid: readTrimmedString(data.verifiedByUid),
    updatedAtEpochMs: readExactInt(data.updatedAtEpochMs) ?? 0,
  };
}

export function parseAdminSeriesDocument(
  docId: string,
  data: Record<string, unknown>,
  episodes: AdminCatalogEpisodeRecord[],
  episodesLoadError: string | null,
  rights: AdminSeriesRightsLoadState
): AdminCatalogSeriesRecord {
  const cleanDocId = docId.trim();
  const seriesId = readTrimmedString(data.seriesId) || cleanDocId;
  const rawPubStatus = readTrimmedString(data.publicationStatus);
  const publicationStatus: AdminSeriesPublicationStatus = ALLOWED_PUBLICATION_STATUSES.has(
    rawPubStatus as Exclude<AdminSeriesPublicationStatus, 'unknown'>
  )
    ? (rawPubStatus as AdminSeriesPublicationStatus)
    : 'unknown';

  const hasDefinedKey = (key: string) =>
    Object.prototype.hasOwnProperty.call(data, key) && data[key] !== undefined;

  const missingDraftKeys = REQUIRED_DRAFT_SERIES_KEYS.filter(
    (key) => !hasDefinedKey(key)
  );
  const schemaWarnings: string[] = [];
  if (missingDraftKeys.length > 0) {
    schemaWarnings.push(`MISSING_REQUIRED_DRAFT_KEYS:${missingDraftKeys.join(',')}`);
  }
  if (publicationStatus === 'publishing') {
    const missingPublishingKeys = REQUIRED_PUBLISHING_SERIES_KEYS.filter(
      (key) => !hasDefinedKey(key)
    );
    if (missingPublishingKeys.length > 0) {
      schemaWarnings.push(
        `MISSING_REQUIRED_PUBLISHING_KEYS:${missingPublishingKeys.join(',')}`
      );
    }
  }
  if (publicationStatus === 'published') {
    const missingPublishedKeys = REQUIRED_PUBLISHED_SERIES_KEYS.filter(
      (key) => !hasDefinedKey(key)
    );
    if (missingPublishedKeys.length > 0) {
      schemaWarnings.push(
        `MISSING_REQUIRED_PUBLISHED_KEYS:${missingPublishedKeys.join(',')}`
      );
    }
  }
  if (publicationStatus === 'unknown') {
    schemaWarnings.push('UNKNOWN_PUBLICATION_STATUS');
  }

  const rawCast = Array.isArray(data.cast)
    ? data.cast
        .filter((item): item is string => typeof item === 'string')
        .map((item) => item.trim())
        .filter((item) => item.length > 0)
    : [];

  return {
    id: cleanDocId,
    seriesId,
    title: readTrimmedString(data.title) || cleanDocId,
    tagline: readTrimmedString(data.tagline),
    description: readTrimmedString(data.description),
    category: readTrimmedString(data.category) || 'unknown',
    secondaryCategory: readOptionalTrimmedString(data.secondaryCategory),
    coverKey: readOptionalTrimmedString(data.coverKey),
    coverImageUrl: readTrimmedString(data.coverImageUrl),
    rating: readFiniteNumber(data.rating),
    releaseYear: readExactInt(data.releaseYear),
    cast: rawCast,
    director: readTrimmedString(data.director),
    ageRating: readTrimmedString(data.ageRating),
    viewsCount: readExactInt(data.viewsCount) ?? 0,
    viewsCountLabel: readTrimmedString(data.viewsCountLabel),
    isFeatured: data.isFeatured === true,
    isExclusive: data.isExclusive === true,
    isPublished: data.isPublished === true,
    publicationStatus,
    publicCatalogEligible: data.publicCatalogEligible === true,
    rightsExpireAtEpochMs: readExactInt(data.rightsExpireAtEpochMs) ?? 0,
    rightsHolder: readTrimmedString(data.rightsHolder),
    licenseType: readTrimmedString(data.licenseType),
    totalEpisodesCount: readExactInt(data.totalEpisodesCount) ?? episodes.length,
    publishedEpisodesCount: readExactInt(data.publishedEpisodesCount) ?? 0,
    publishedToAudienceEpisodesCount:
      readExactInt(data.publishedToAudienceEpisodesCount) ?? 0,
    lastPublishedBatchIndex: readExactInt(data.lastPublishedBatchIndex),
    totalPublishBatches: readExactInt(data.totalPublishBatches),
    lastMutatedEpisodeId: readOptionalTrimmedString(data.lastMutatedEpisodeId),
    updatedAtEpochMs: readExactInt(data.updatedAtEpochMs) ?? 0,
    updatedByUid: readOptionalTrimmedString(data.updatedByUid),
    isLegacyDemo: isLegacyDemoSeries(cleanDocId, data),
    legacyTimestampMatched: isLegacyDemoSeriesTimestampMatch(cleanDocId, data),
    episodes,
    episodesLoadError,
    rights,
    schemaWarnings,
  };
}

export function createFirestoreAdminCatalogReader(
  db: Firestore,
  timeoutMs = DEFAULT_CATALOG_READ_TIMEOUT_MS
): AdminCatalogReader {
  return {
    async listSeries(): Promise<RawFirestoreDocItem[]> {
      const snap = await withReadTimeout(
        getDocsFromServer(collection(db, 'series')),
        'series',
        timeoutMs
      );
      return snap.docs.map((item) => ({
        id: item.id,
        data: item.data() as Record<string, unknown>,
      }));
    },

    async listEpisodes(seriesId: string): Promise<RawFirestoreDocItem[]> {
      const path = `series/${seriesId}/episodes`;
      const snap = await withReadTimeout(
        getDocsFromServer(collection(db, 'series', seriesId, 'episodes')),
        path,
        timeoutMs
      );
      return snap.docs.map((item) => ({
        id: item.id,
        data: item.data() as Record<string, unknown>,
      }));
    },

    async getSeriesRights(seriesId: string): Promise<RawFirestoreSingleDoc> {
      const path = `series_rights/${seriesId}`;
      const snap = await withReadTimeout(
        getDocFromServer(doc(db, 'series_rights', seriesId)),
        path,
        timeoutMs
      );
      return {
        exists: snap.exists(),
        data: snap.exists() ? (snap.data() as Record<string, unknown>) : undefined,
      };
    },
  };
}

function isAuthorizedAdminProfile(
  profile: VerifiedAdminProfile | null | undefined
): profile is VerifiedAdminProfile {
  if (!profile) {
    return false;
  }
  const hasUid = typeof profile.uid === 'string' && profile.uid.trim().length > 0;
  const hasAllowedRole = profile.role === 'admin' || profile.role === 'owner';
  const hasAllowedLevel =
    profile.accessLevel === 'admin' ||
    profile.accessLevel === 'secondary_owner' ||
    profile.accessLevel === 'primary_owner';
  return hasUid && hasAllowedRole && hasAllowedLevel;
}

/**
 * Strictly READ-ONLY Admin Series Catalog loader.
 * - Fail Closed: refuses to query Firestore unless caller holds a server-verified admin profile.
 * - Includes Legacy / Demo records (`series_crimson_shadow` + its episodes) without exclusion.
 * - Reads `series_rights/{seriesId}` ONLY for verified Primary Owner (`isPrimaryOwner === true`).
 * - Performs ZERO writes, ZERO deletes, ZERO auto-cleanup, and ZERO migrations.
 */
export async function loadAdminSeriesCatalogWithReader(
  profile: VerifiedAdminProfile | null | undefined,
  reader: AdminCatalogReader
): Promise<AdminCatalogLoadOutcome> {
  if (!isAuthorizedAdminProfile(profile)) {
    return {
      status: 'unauthorized',
      errorCode: 'ADMIN_SESSION_REQUIRED',
      errorDetail: 'A server-verified admin profile is required to read the admin catalog.',
    };
  }

  let rawSeriesDocs: RawFirestoreDocItem[];
  try {
    rawSeriesDocs = await reader.listSeries();
  } catch (err) {
    const code = extractErrorCode(err);
    if (code === 'catalog-read-timeout' || code.includes('deadline-exceeded')) {
      return {
        status: 'error',
        errorCode: 'SERIES_READ_TIMEOUT',
        errorDetail: extractErrorMessage(err),
      };
    }
    if (code.includes('permission-denied')) {
      return {
        status: 'error',
        errorCode: 'SERIES_PERMISSION_DENIED',
        errorDetail: extractErrorMessage(err),
      };
    }
    return {
      status: 'error',
      errorCode: 'SERIES_READ_ERROR',
      errorDetail: extractErrorMessage(err),
    };
  }

  const parsedSeriesList = await Promise.all(
    rawSeriesDocs.map(async (rawSeries) => {
      const seriesId = rawSeries.id.trim();

      let episodes: AdminCatalogEpisodeRecord[] = [];
      let episodesLoadError: string | null = null;
      try {
        const rawEpisodes = await reader.listEpisodes(seriesId);
        episodes = rawEpisodes
          .map((epDoc) => parseAdminEpisodeDocument(seriesId, epDoc.id, epDoc.data))
          .sort((a, b) => {
            if (a.episodeNumber !== b.episodeNumber) {
              return a.episodeNumber - b.episodeNumber;
            }
            return a.episodeId.localeCompare(b.episodeId);
          });
      } catch (epErr) {
        episodesLoadError = extractErrorMessage(epErr);
      }

      let rights: AdminSeriesRightsLoadState;
      if (profile.isPrimaryOwner) {
        try {
          const rightsSnap = await reader.getSeriesRights(seriesId);
          if (!rightsSnap.exists || !rightsSnap.data) {
            rights = { status: 'missing' };
          } else {
            rights = {
              status: 'loaded',
              record: parseAdminSeriesRightsDocument(seriesId, rightsSnap.data),
            };
          }
        } catch (rightsErr) {
          rights = {
            status: 'error',
            errorCode: extractErrorCode(rightsErr) || 'rights-read-error',
            message: extractErrorMessage(rightsErr),
          };
        }
      } else {
        rights = { status: 'restricted_non_primary_owner' };
      }

      return parseAdminSeriesDocument(
        seriesId,
        rawSeries.data,
        episodes,
        episodesLoadError,
        rights
      );
    })
  );

  const sortedSeries = [...parsedSeriesList].sort((a, b) => {
    if (b.updatedAtEpochMs !== a.updatedAtEpochMs) {
      return b.updatedAtEpochMs - a.updatedAtEpochMs;
    }
    return a.id.localeCompare(b.id);
  });

  const legacySeries = sortedSeries.filter((s) => s.isLegacyDemo).length;
  const totalEpisodes = sortedSeries.reduce((sum, s) => sum + s.episodes.length, 0);

  return {
    status: 'loaded',
    series: sortedSeries,
    counts: {
      totalSeries: sortedSeries.length,
      productionSeries: sortedSeries.length - legacySeries,
      legacySeries,
      totalEpisodes,
    },
    loadedAtIso: new Date().toISOString(),
  };
}

export async function loadAdminSeriesCatalog(
  profile: VerifiedAdminProfile | null | undefined
): Promise<AdminCatalogLoadOutcome> {
  if (!isAuthorizedAdminProfile(profile)) {
    return {
      status: 'unauthorized',
      errorCode: 'ADMIN_SESSION_REQUIRED',
      errorDetail: 'A server-verified admin profile is required to read the admin catalog.',
    };
  }

  const client = getFirebaseClient();
  if (!client.configured || !client.db) {
    return {
      status: 'error',
      errorCode: 'FIREBASE_NOT_CONFIGURED',
      errorDetail: `Missing env keys: ${client.missingKeys.join(', ')}`,
    };
  }

  const reader = createFirestoreAdminCatalogReader(client.db);
  return loadAdminSeriesCatalogWithReader(profile, reader);
}
