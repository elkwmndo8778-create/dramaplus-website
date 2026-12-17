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
  AdminLicenseType,
  AdminSeriesPublicationStatus,
  AdminSeriesRightsLicenseStatus,
  AdminSeriesRightsLoadState,
  AdminSeriesRightsRecord,
  AdminSeriesRightsValidationIssue,
  AdminSeriesRightsValidationResult,
  EpisodeLockMetadataStatus,
} from '../types/adminCatalog';


/**
 * Read-only compatibility snapshot for the production rules supplied for Phase 3.
 * This is a documented policy baseline, not a live rules fetch or a write probe.
 */
export interface AdminProductionCompatibilityItem {
  area: 'series' | 'episodes' | 'series_rights';
  status: 'restricted_schema' | 'access_denied';
  allowedFields: readonly string[];
  blockedFields: readonly string[];
  explanationAr: string;
  explanationEn: string;
}

export const ADMIN_PRODUCTION_COMPATIBILITY: readonly AdminProductionCompatibilityItem[] = [
  {
    area: 'series',
    status: 'restricted_schema',
    allowedFields: ['seriesId', 'title', 'category', 'description', 'coverKey', 'rating', 'isFeatured', 'isExclusive', 'updatedByUid', 'updatedAtEpochMs'],
    blockedFields: ['publicationStatus', 'isPublished', 'publicCatalogEligible', 'rightsExpireAtEpochMs', 'rightsHolder', 'licenseType', 'totalEpisodesCount', 'publishedEpisodesCount', 'publishedToAudienceEpisodesCount', 'releaseYear', 'cast', 'director', 'ageRating', 'coverImageUrl'],
    explanationAr: 'قواعد الإنتاج تسمح بقائمة حقول محددة فقط؛ الحقول الإضافية لا يمكن كتابتها وفق hasOnly.',
    explanationEn: 'Production rules allow an exact field allowlist; additional fields are rejected by hasOnly.',
  },
  {
    area: 'episodes',
    status: 'restricted_schema',
    allowedFields: ['episodeId', 'seriesId', 'episodeNumber', 'title', 'synopsis', 'durationLabel', 'videoUrl', 'updatedByUid', 'updatedAtEpochMs'],
    blockedFields: ['durationSeconds', 'isPublished', 'seriesIsPublished', 'isLockedByDefault', 'unlockCostCoins'],
    explanationAr: 'مخطط الحلقات المنشور لا يتضمن حقول حالة النشر أو القفل أو تكلفة الفتح.',
    explanationEn: 'The deployed episode allowlist does not include publication, lock, or unlock-cost metadata.',
  },
  {
    area: 'series_rights',
    status: 'access_denied',
    allowedFields: [],
    blockedFields: ['series_rights/{seriesId}'],
    explanationAr: 'لا توجد قاعدة match لمسار series_rights؛ قاعدة المنع النهائية تمنع القراءة والكتابة.',
    explanationEn: 'No match rule exists for series_rights; the final deny-all rule blocks reads and writes.',
  },
] as const;

export function getAdminProductionCompatibility(): readonly AdminProductionCompatibilityItem[] {
  return ADMIN_PRODUCTION_COMPATIBILITY;
}

export const LEGACY_DEMO_SERIES_ID = 'series_crimson_shadow';
export const LEGACY_DEMO_SERIES_TIMESTAMP_MS = 1794685463901;
export const LEGACY_DEMO_EPISODE_ID = 'series_crimson_shadow_ep_5_3846';

const ALLOWED_PUBLICATION_STATUSES = new Set<
  Exclude<AdminSeriesPublicationStatus, 'unknown'>
>(['draft', 'publishing', 'published', 'unpublishing']);

/**
 * Exact license types enforced by `isValidLicenseType` in `firestore.rules`
 * and `ALLOWED_LICENSE_TYPES` in Android `FirebaseCloudManager`.
 */
export const ALLOWED_LICENSE_TYPES = [
  'original',
  'exclusive_license',
  'non_exclusive_license',
  'creative_commons',
  'public_domain',
] as const satisfies readonly AdminLicenseType[];

const ALLOWED_LICENSE_TYPE_SET = new Set<string>(ALLOWED_LICENSE_TYPES);

/**
 * 9 keys strictly required by `isValidSeriesRightsSchema` in `firestore.rules`
 * and `validateSeriesRightsDocAgainstRules` in Android `FirebaseCloudManager`.
 */
export const REQUIRED_SERIES_RIGHTS_KEYS = [
  'seriesId',
  'rightsHolder',
  'licenseType',
  'contractReferenceNumber',
  'contractSummaryAndTerms',
  'authorizedRegions',
  'licenseValidFromEpochMs',
  'verifiedByUid',
  'updatedAtEpochMs',
] as const;

/**
 * 4 optional keys permitted by `isValidSeriesRightsSchema` in `firestore.rules`.
 * Absence (`undefined` or `null`) is valid and never treated as an error.
 */
export const OPTIONAL_SERIES_RIGHTS_KEYS = [
  'licenseExpiresAtEpochMs',
  'contractDocumentSha256',
  'licensorContactEmail',
  'internalNotes',
] as const;

export const ALLOWED_SERIES_RIGHTS_KEYS = [
  ...REQUIRED_SERIES_RIGHTS_KEYS,
  ...OPTIONAL_SERIES_RIGHTS_KEYS,
] as const;

const ALLOWED_SERIES_RIGHTS_KEY_SET = new Set<string>(ALLOWED_SERIES_RIGHTS_KEYS);
const SHA256_HEX_REGEX = /^[a-fA-F0-9]{64}$/;

export function isValidLicenseType(value: unknown): value is AdminLicenseType {
  return typeof value === 'string' && ALLOWED_LICENSE_TYPE_SET.has(value);
}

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

export interface AdminSeriesRightsParentParity {
  rightsHolder?: string | null;
  licenseType?: string | null;
  publicationStatus?: AdminSeriesPublicationStatus;
}

/**
 * Strictly READ-ONLY parser for `/series_rights/{seriesId}` preserving all 13 fields.
 * Never fabricates missing optional or required values; absent/non-conforming fields resolve to `null`.
 */
export function parseAdminSeriesRightsDocument(
  _seriesId: string,
  data: Record<string, unknown>
): AdminSeriesRightsRecord {
  return {
    seriesId: readOptionalTrimmedString(data.seriesId),
    rightsHolder: readOptionalTrimmedString(data.rightsHolder),
    licenseType: readOptionalTrimmedString(data.licenseType),
    contractReferenceNumber: readOptionalTrimmedString(data.contractReferenceNumber),
    contractSummaryAndTerms: readOptionalTrimmedString(data.contractSummaryAndTerms),
    authorizedRegions: readOptionalTrimmedString(data.authorizedRegions),
    licenseValidFromEpochMs: readExactInt(data.licenseValidFromEpochMs),
    licenseExpiresAtEpochMs:
      data.licenseExpiresAtEpochMs === null || data.licenseExpiresAtEpochMs === undefined
        ? null
        : readExactInt(data.licenseExpiresAtEpochMs),
    contractDocumentSha256: readOptionalTrimmedString(data.contractDocumentSha256),
    licensorContactEmail: readOptionalTrimmedString(data.licensorContactEmail),
    internalNotes: readOptionalTrimmedString(data.internalNotes),
    verifiedByUid: readOptionalTrimmedString(data.verifiedByUid),
    updatedAtEpochMs: readExactInt(data.updatedAtEpochMs),
  };
}

/**
 * Validates a `/series_rights/{seriesId}` document against `isValidSeriesRightsSchema`
 * in `firestore.rules` (lines 660–685) and Android `validateSeriesRightsDocAgainstRules`,
 * compares parity with parent `/series/{seriesId}` (`seriesId`, `rightsHolder`, `licenseType`),
 * and classifies the license status into one of 6 states:
 * `not_started` | `active` | `expired` | `perpetual` | `invalid` | `mismatch`.
 *
 * Strictly READ-ONLY: performs zero auto-correction or mutation of Firestore data.
 */
export function validateAdminSeriesRightsDocument(
  parentSeriesId: string,
  data: Record<string, unknown>,
  parentParity?: AdminSeriesRightsParentParity,
  nowEpochMs = Date.now()
): AdminSeriesRightsValidationResult {
  const cleanParentSeriesId = parentSeriesId.trim();
  const issues: AdminSeriesRightsValidationIssue[] = [];
  const mismatchWarnings: AdminSeriesRightsValidationIssue[] = [];
  const missingRequiredFields: string[] = [];
  const unexpectedFields: string[] = [];

  const hasNonNullKey = (key: string): boolean =>
    Object.prototype.hasOwnProperty.call(data, key) &&
    data[key] !== undefined &&
    data[key] !== null;

  // 1. Required keys presence (9 required keys in firestore.rules)
  for (const key of REQUIRED_SERIES_RIGHTS_KEYS) {
    if (!hasNonNullKey(key)) {
      missingRequiredFields.push(key);
      issues.push({
        code: 'MISSING_REQUIRED_FIELD',
        field: key,
        severity: 'error',
        messageAr: `الحقل الإلزامي (${key}) مفقود في وثيقة الحقوق.`,
        messageEn: `Required field (${key}) is missing from series_rights document.`,
      });
    }
  }

  // 2. Unexpected keys check (13 allowed keys in firestore.rules)
  for (const key of Object.keys(data)) {
    if (!ALLOWED_SERIES_RIGHTS_KEY_SET.has(key)) {
      unexpectedFields.push(key);
      issues.push({
        code: 'UNEXPECTED_FIELD',
        field: key,
        severity: 'error',
        messageAr: `الحقل (${key}) غير مسموح به ضمن مخطط series_rights المعتمد.`,
        messageEn: `Field (${key}) is not permitted by the approved series_rights schema.`,
      });
    }
  }

  // 3. seriesId validation + parent match
  let hasSeriesIdMismatch = false;
  if (hasNonNullKey('seriesId')) {
    const rawSeriesId = data.seriesId;
    if (typeof rawSeriesId !== 'string') {
      issues.push({
        code: 'INVALID_FIELD_TYPE',
        field: 'seriesId',
        severity: 'error',
        messageAr: 'حقل seriesId يجب أن يكون نصاً.',
        messageEn: 'Field seriesId must be a string.',
      });
    } else if (rawSeriesId.trim().length < 1 || rawSeriesId.length > 128) {
      issues.push({
        code: 'INVALID_STRING_LENGTH',
        field: 'seriesId',
        severity: 'error',
        messageAr: 'حقل seriesId يجب أن يكون بين 1 و 128 حرفاً.',
        messageEn: 'Field seriesId must be between 1 and 128 characters.',
      });
    } else if (rawSeriesId !== cleanParentSeriesId) {
      hasSeriesIdMismatch = true;
      mismatchWarnings.push({
        code: 'SERIES_ID_MISMATCH',
        field: 'seriesId',
        severity: 'error',
        messageAr: `عدم تطابق seriesId: القيمة في وثيقة الحقوق (${rawSeriesId}) تختلف عن المسلسل الأب (${cleanParentSeriesId}).`,
        messageEn: `seriesId mismatch: rights document (${rawSeriesId}) does not match parent series (${cleanParentSeriesId}).`,
      });
    }
  }

  // 4. rightsHolder (string 1..160)
  let validRightsHolder: string | null = null;
  if (hasNonNullKey('rightsHolder')) {
    const rawHolder = data.rightsHolder;
    if (typeof rawHolder !== 'string') {
      issues.push({
        code: 'INVALID_FIELD_TYPE',
        field: 'rightsHolder',
        severity: 'error',
        messageAr: 'حقل rightsHolder يجب أن يكون نصاً.',
        messageEn: 'Field rightsHolder must be a string.',
      });
    } else if (rawHolder.trim().length < 1 || rawHolder.length > 160) {
      issues.push({
        code: 'INVALID_STRING_LENGTH',
        field: 'rightsHolder',
        severity: 'error',
        messageAr: 'حقل rightsHolder يجب أن يكون بين 1 و 160 حرفاً.',
        messageEn: 'Field rightsHolder must be between 1 and 160 characters.',
      });
    } else {
      validRightsHolder = rawHolder;
    }
  }

  // 5. licenseType (allowed 5 enum values)
  let validLicenseType: AdminLicenseType | null = null;
  if (hasNonNullKey('licenseType')) {
    const rawLic = data.licenseType;
    if (typeof rawLic !== 'string') {
      issues.push({
        code: 'INVALID_FIELD_TYPE',
        field: 'licenseType',
        severity: 'error',
        messageAr: 'حقل licenseType يجب أن يكون نصاً.',
        messageEn: 'Field licenseType must be a string.',
      });
    } else if (!isValidLicenseType(rawLic)) {
      issues.push({
        code: 'INVALID_LICENSE_TYPE',
        field: 'licenseType',
        severity: 'error',
        messageAr: `قيمة licenseType غير معتمدة (${rawLic}). القيم المسموحة: ${ALLOWED_LICENSE_TYPES.join(', ')}.`,
        messageEn: `Unsupported licenseType value (${rawLic}). Allowed values: ${ALLOWED_LICENSE_TYPES.join(', ')}.`,
      });
    } else {
      validLicenseType = rawLic;
    }
  }

  // 6. contractReferenceNumber (string 1..120)
  if (hasNonNullKey('contractReferenceNumber')) {
    const rawRef = data.contractReferenceNumber;
    if (typeof rawRef !== 'string') {
      issues.push({
        code: 'INVALID_FIELD_TYPE',
        field: 'contractReferenceNumber',
        severity: 'error',
        messageAr: 'حقل contractReferenceNumber يجب أن يكون نصاً.',
        messageEn: 'Field contractReferenceNumber must be a string.',
      });
    } else if (rawRef.trim().length < 1 || rawRef.length > 120) {
      issues.push({
        code: 'INVALID_STRING_LENGTH',
        field: 'contractReferenceNumber',
        severity: 'error',
        messageAr: 'حقل contractReferenceNumber يجب أن يكون بين 1 و 120 حرفاً.',
        messageEn: 'Field contractReferenceNumber must be between 1 and 120 characters.',
      });
    }
  }

  // 7. contractSummaryAndTerms (string 10..5000)
  if (hasNonNullKey('contractSummaryAndTerms')) {
    const rawSummary = data.contractSummaryAndTerms;
    if (typeof rawSummary !== 'string') {
      issues.push({
        code: 'INVALID_FIELD_TYPE',
        field: 'contractSummaryAndTerms',
        severity: 'error',
        messageAr: 'حقل contractSummaryAndTerms يجب أن يكون نصاً.',
        messageEn: 'Field contractSummaryAndTerms must be a string.',
      });
    } else if (rawSummary.trim().length < 10 || rawSummary.length > 5000) {
      issues.push({
        code: 'INVALID_STRING_LENGTH',
        field: 'contractSummaryAndTerms',
        severity: 'error',
        messageAr: 'حقل contractSummaryAndTerms يجب أن يكون بين 10 و 5000 حرف.',
        messageEn: 'Field contractSummaryAndTerms must be between 10 and 5000 characters.',
      });
    }
  }

  // 8. authorizedRegions (string 1..120)
  if (hasNonNullKey('authorizedRegions')) {
    const rawRegions = data.authorizedRegions;
    if (typeof rawRegions !== 'string') {
      issues.push({
        code: 'INVALID_FIELD_TYPE',
        field: 'authorizedRegions',
        severity: 'error',
        messageAr: 'حقل authorizedRegions يجب أن يكون نصاً.',
        messageEn: 'Field authorizedRegions must be a string.',
      });
    } else if (rawRegions.trim().length < 1 || rawRegions.length > 120) {
      issues.push({
        code: 'INVALID_STRING_LENGTH',
        field: 'authorizedRegions',
        severity: 'error',
        messageAr: 'حقل authorizedRegions يجب أن يكون بين 1 و 120 حرفاً.',
        messageEn: 'Field authorizedRegions must be between 1 and 120 characters.',
      });
    }
  }

  // 9. licenseValidFromEpochMs (int >= 0)
  let validFromEpochMs: number | null = null;
  if (hasNonNullKey('licenseValidFromEpochMs')) {
    const parsedValidFrom = readExactInt(data.licenseValidFromEpochMs);
    if (parsedValidFrom === null || parsedValidFrom < 0) {
      issues.push({
        code: 'INVALID_EPOCH_TIMESTAMP',
        field: 'licenseValidFromEpochMs',
        severity: 'error',
        messageAr: 'حقل licenseValidFromEpochMs يجب أن يكون طابعاً زمنياً صحيحاً غير سالب (Epoch ms).',
        messageEn: 'Field licenseValidFromEpochMs must be a non-negative integer Epoch timestamp (ms).',
      });
    } else {
      validFromEpochMs = parsedValidFrom;
    }
  }

  // 10. licenseExpiresAtEpochMs (optional: null/undefined = perpetual; otherwise int > licenseValidFromEpochMs)
  let validExpiresAtEpochMs: number | null = null;
  if (hasNonNullKey('licenseExpiresAtEpochMs')) {
    const parsedExpiresAt = readExactInt(data.licenseExpiresAtEpochMs);
    if (parsedExpiresAt === null || parsedExpiresAt < 0) {
      issues.push({
        code: 'INVALID_EPOCH_TIMESTAMP',
        field: 'licenseExpiresAtEpochMs',
        severity: 'error',
        messageAr: 'حقل licenseExpiresAtEpochMs يجب أن يكون طابعاً زمنياً صحيحاً غير سالب أو فارغاً (null).',
        messageEn: 'Field licenseExpiresAtEpochMs must be a non-negative integer Epoch timestamp (ms) or null.',
      });
    } else if (validFromEpochMs !== null && parsedExpiresAt <= validFromEpochMs) {
      issues.push({
        code: 'EXPIRY_NOT_AFTER_VALID_FROM',
        field: 'licenseExpiresAtEpochMs',
        severity: 'error',
        messageAr: `تاريخ انتهاء الترخيص (${parsedExpiresAt}) يجب أن يكون بعد تاريخ بداية السريان (${validFromEpochMs}).`,
        messageEn: `License expiry (${parsedExpiresAt}) must be strictly after licenseValidFromEpochMs (${validFromEpochMs}).`,
      });
    } else {
      validExpiresAtEpochMs = parsedExpiresAt;
    }
  }

  // 11. contractDocumentSha256 (optional: null/undefined or 64-char hex)
  if (hasNonNullKey('contractDocumentSha256')) {
    const rawSha = data.contractDocumentSha256;
    if (typeof rawSha !== 'string' || !SHA256_HEX_REGEX.test(rawSha)) {
      issues.push({
        code: 'INVALID_SHA256_HEX',
        field: 'contractDocumentSha256',
        severity: 'error',
        messageAr: 'حقل contractDocumentSha256 يجب أن يكون بصمة SHA-256 سداسية عشرية من 64 حرفاً.',
        messageEn: 'Field contractDocumentSha256 must be a 64-character hexadecimal SHA-256 digest.',
      });
    }
  }

  // 12. licensorContactEmail (optional: null/undefined or string 3..254)
  if (hasNonNullKey('licensorContactEmail')) {
    const rawEmail = data.licensorContactEmail;
    if (typeof rawEmail !== 'string' || rawEmail.trim().length < 3 || rawEmail.length > 254) {
      issues.push({
        code: 'INVALID_CONTACT_EMAIL',
        field: 'licensorContactEmail',
        severity: 'error',
        messageAr: 'حقل licensorContactEmail يجب أن يكون نصاً بين 3 و 254 حرفاً.',
        messageEn: 'Field licensorContactEmail must be a string between 3 and 254 characters.',
      });
    }
  }

  // 13. internalNotes (optional: null/undefined or string <= 1000)
  if (hasNonNullKey('internalNotes')) {
    const rawNotes = data.internalNotes;
    if (typeof rawNotes !== 'string') {
      issues.push({
        code: 'INVALID_FIELD_TYPE',
        field: 'internalNotes',
        severity: 'error',
        messageAr: 'حقل internalNotes يجب أن يكون نصاً.',
        messageEn: 'Field internalNotes must be a string.',
      });
    } else if (rawNotes.length > 1000) {
      issues.push({
        code: 'INVALID_STRING_LENGTH',
        field: 'internalNotes',
        severity: 'error',
        messageAr: 'حقل internalNotes يجب ألا يتجاوز 1000 حرف.',
        messageEn: 'Field internalNotes must not exceed 1000 characters.',
      });
    }
  }

  // 14. verifiedByUid (non-empty string)
  if (hasNonNullKey('verifiedByUid')) {
    const rawUid = data.verifiedByUid;
    if (typeof rawUid !== 'string' || rawUid.trim().length < 1 || rawUid.length > 128) {
      issues.push({
        code: 'INVALID_VERIFIED_BY_UID',
        field: 'verifiedByUid',
        severity: 'error',
        messageAr: 'حقل verifiedByUid يجب أن يكون معرف مستخدم غير فارغ (1 إلى 128 حرفاً).',
        messageEn: 'Field verifiedByUid must be a non-empty user ID string (1 to 128 characters).',
      });
    }
  }

  // 15. updatedAtEpochMs (int >= 0)
  if (hasNonNullKey('updatedAtEpochMs')) {
    const parsedUpdatedAt = readExactInt(data.updatedAtEpochMs);
    if (parsedUpdatedAt === null || parsedUpdatedAt < 0) {
      issues.push({
        code: 'INVALID_EPOCH_TIMESTAMP',
        field: 'updatedAtEpochMs',
        severity: 'error',
        messageAr: 'حقل updatedAtEpochMs يجب أن يكون طابعاً زمنياً صحيحاً غير سالب (Epoch ms).',
        messageEn: 'Field updatedAtEpochMs must be a non-negative integer Epoch timestamp (ms).',
      });
    }
  }

  // 16. Parent series parity comparison (rightsHolder & licenseType)
  const parentHolder = readOptionalTrimmedString(parentParity?.rightsHolder);
  const parentLicType = readOptionalTrimmedString(parentParity?.licenseType);
  const requireParentParity =
    parentParity?.publicationStatus === 'publishing' ||
    parentParity?.publicationStatus === 'published';

  if (
    validRightsHolder !== null &&
    (parentHolder !== null || requireParentParity) &&
    (parentHolder ?? '') !== validRightsHolder
  ) {
    mismatchWarnings.push({
      code: 'RIGHTS_HOLDER_MISMATCH',
      field: 'rightsHolder',
      severity: 'warning',
      messageAr: `عدم تطابق rightsHolder بين وثيقة الحقوق (${validRightsHolder}) ووثيقة المسلسل الأب (${parentHolder ?? 'غير محدد'}).`,
      messageEn: `rightsHolder mismatch between series_rights (${validRightsHolder}) and parent series (${parentHolder ?? 'not set'}).`,
    });
  }

  if (
    validLicenseType !== null &&
    (parentLicType !== null || requireParentParity) &&
    (parentLicType ?? '') !== validLicenseType
  ) {
    mismatchWarnings.push({
      code: 'LICENSE_TYPE_MISMATCH',
      field: 'licenseType',
      severity: 'warning',
      messageAr: `عدم تطابق licenseType بين وثيقة الحقوق (${validLicenseType}) ووثيقة المسلسل الأب (${parentLicType ?? 'غير محدد'}).`,
      messageEn: `licenseType mismatch between series_rights (${validLicenseType}) and parent series (${parentLicType ?? 'not set'}).`,
    });
  }

  // 17. License status classification
  const isSchemaValid = issues.length === 0 && !hasSeriesIdMismatch;
  const hasMismatch = mismatchWarnings.length > 0;
  let licenseStatus: AdminSeriesRightsLicenseStatus;

  if (issues.length > 0) {
    licenseStatus = 'invalid';
  } else if (hasMismatch) {
    licenseStatus = 'mismatch';
  } else if (validFromEpochMs === null) {
    licenseStatus = 'invalid';
  } else if (nowEpochMs < validFromEpochMs) {
    licenseStatus = 'not_started';
  } else if (validExpiresAtEpochMs === null) {
    licenseStatus = 'perpetual';
  } else if (nowEpochMs >= validExpiresAtEpochMs) {
    licenseStatus = 'expired';
  } else {
    licenseStatus = 'active';
  }

  return {
    isValid: isSchemaValid && !hasMismatch,
    isSchemaValid,
    hasMismatch,
    licenseStatus,
    missingRequiredFields,
    unexpectedFields,
    issues,
    mismatchWarnings,
    evaluatedAtEpochMs: nowEpochMs,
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
  reader: AdminCatalogReader,
  nowEpochMs = Date.now()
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
      const rawPubStatus = readTrimmedString(rawSeries.data.publicationStatus);
      const parentPublicationStatus: AdminSeriesPublicationStatus =
        ALLOWED_PUBLICATION_STATUSES.has(
          rawPubStatus as Exclude<AdminSeriesPublicationStatus, 'unknown'>
        )
          ? (rawPubStatus as AdminSeriesPublicationStatus)
          : 'unknown';
      const parentParity: AdminSeriesRightsParentParity = {
        rightsHolder: readOptionalTrimmedString(rawSeries.data.rightsHolder),
        licenseType: readOptionalTrimmedString(rawSeries.data.licenseType),
        publicationStatus: parentPublicationStatus,
      };

      const episodesPromise = Promise.resolve()
        .then(() => reader.listEpisodes(seriesId))
        .then((rawEpisodes) => ({
          episodes: rawEpisodes
            .map((epDoc) => parseAdminEpisodeDocument(seriesId, epDoc.id, epDoc.data))
            .sort((a, b) => {
              if (a.episodeNumber !== b.episodeNumber) {
                return a.episodeNumber - b.episodeNumber;
              }
              return a.episodeId.localeCompare(b.episodeId);
            }),
          episodesLoadError: null as string | null,
        }))
        .catch((epErr) => ({
          episodes: [] as AdminCatalogEpisodeRecord[],
          episodesLoadError: extractErrorMessage(epErr),
        }));

      const rightsPromise: Promise<AdminSeriesRightsLoadState> = profile.isPrimaryOwner
        ? Promise.resolve()
            .then(() => reader.getSeriesRights(seriesId))
            .then((rightsSnap): AdminSeriesRightsLoadState => {
              if (!rightsSnap.exists || !rightsSnap.data) {
                return { status: 'missing' };
              }
              const record = parseAdminSeriesRightsDocument(seriesId, rightsSnap.data);
              const validation = validateAdminSeriesRightsDocument(
                seriesId,
                rightsSnap.data,
                parentParity,
                nowEpochMs
              );
              return {
                status: 'loaded',
                record,
                validation,
              };
            })
            .catch((rightsErr): AdminSeriesRightsLoadState => ({
              status: 'error',
              errorCode: extractErrorCode(rightsErr) || 'rights-read-error',
              message: extractErrorMessage(rightsErr),
            }))
        : Promise.resolve<AdminSeriesRightsLoadState>({
            status: 'restricted_non_primary_owner',
          });

      const [{ episodes, episodesLoadError }, rights] = await Promise.all([
        episodesPromise,
        rightsPromise,
      ]);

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
