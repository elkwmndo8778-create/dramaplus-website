export type AdminSeriesPublicationStatus =
  | 'draft'
  | 'publishing'
  | 'published'
  | 'unpublishing'
  | 'unknown';

export type EpisodeLockMetadataStatus =
  | 'EXPLICIT_UNLOCKED'
  | 'EXPLICIT_LOCKED'
  | 'INVALID_OR_MISSING_LOCK_METADATA';

export interface AdminCatalogEpisodeRecord {
  id: string;
  episodeId: string;
  seriesId: string;
  episodeNumber: number;
  title: string;
  synopsis: string;
  durationLabel: string;
  durationSeconds: number;
  videoUrl: string;
  isPublished: boolean;
  seriesIsPublished: boolean;
  isLockedByDefault: boolean;
  unlockCostCoins: number;
  lockMetadataStatus: EpisodeLockMetadataStatus;
  updatedAtEpochMs: number;
  updatedByUid: string | null;
  isLegacyDemo: boolean;
  schemaWarnings: string[];
}

export type AdminLicenseType =
  | 'original'
  | 'exclusive_license'
  | 'non_exclusive_license'
  | 'creative_commons'
  | 'public_domain';

export type AdminSeriesRightsLicenseStatus =
  | 'not_started'
  | 'active'
  | 'expired'
  | 'perpetual'
  | 'invalid'
  | 'mismatch';

export type AdminSeriesRightsValidationIssueCode =
  | 'MISSING_REQUIRED_FIELD'
  | 'UNEXPECTED_FIELD'
  | 'INVALID_FIELD_TYPE'
  | 'INVALID_STRING_LENGTH'
  | 'INVALID_LICENSE_TYPE'
  | 'INVALID_EPOCH_TIMESTAMP'
  | 'EXPIRY_NOT_AFTER_VALID_FROM'
  | 'INVALID_SHA256_HEX'
  | 'INVALID_CONTACT_EMAIL'
  | 'INVALID_VERIFIED_BY_UID'
  | 'SERIES_ID_MISMATCH'
  | 'RIGHTS_HOLDER_MISMATCH'
  | 'LICENSE_TYPE_MISMATCH';

export interface AdminSeriesRightsValidationIssue {
  code: AdminSeriesRightsValidationIssueCode;
  field: string;
  severity: 'error' | 'warning';
  messageAr: string;
  messageEn: string;
}

export interface AdminSeriesRightsValidationResult {
  isValid: boolean;
  isSchemaValid: boolean;
  hasMismatch: boolean;
  licenseStatus: AdminSeriesRightsLicenseStatus;
  missingRequiredFields: string[];
  unexpectedFields: string[];
  issues: AdminSeriesRightsValidationIssue[];
  mismatchWarnings: AdminSeriesRightsValidationIssue[];
  evaluatedAtEpochMs: number;
}

export interface AdminSeriesRightsRecord {
  seriesId: string | null;
  rightsHolder: string | null;
  licenseType: string | null;
  contractReferenceNumber: string | null;
  contractSummaryAndTerms: string | null;
  authorizedRegions: string | null;
  licenseValidFromEpochMs: number | null;
  licenseExpiresAtEpochMs: number | null;
  contractDocumentSha256: string | null;
  licensorContactEmail: string | null;
  internalNotes: string | null;
  verifiedByUid: string | null;
  updatedAtEpochMs: number | null;
}

export type AdminSeriesRightsLoadState =
  | { status: 'restricted_non_primary_owner' }
  | { status: 'missing' }
  | {
      status: 'loaded';
      record: AdminSeriesRightsRecord;
      validation: AdminSeriesRightsValidationResult;
    }
  | { status: 'error'; errorCode: string; message: string };

export interface AdminCatalogSeriesRecord {
  id: string;
  seriesId: string;
  title: string;
  tagline: string;
  description: string;
  category: string;
  secondaryCategory: string | null;
  coverKey: string | null;
  coverImageUrl: string;
  rating: number | null;
  releaseYear: number | null;
  cast: string[];
  director: string;
  ageRating: string;
  viewsCount: number;
  viewsCountLabel: string;
  isFeatured: boolean;
  isExclusive: boolean;
  isPublished: boolean;
  publicationStatus: AdminSeriesPublicationStatus;
  publicCatalogEligible: boolean;
  rightsExpireAtEpochMs: number;
  rightsHolder: string;
  licenseType: string;
  totalEpisodesCount: number;
  publishedEpisodesCount: number;
  publishedToAudienceEpisodesCount: number;
  lastPublishedBatchIndex: number | null;
  totalPublishBatches: number | null;
  lastMutatedEpisodeId: string | null;
  updatedAtEpochMs: number;
  updatedByUid: string | null;
  isLegacyDemo: boolean;
  legacyTimestampMatched: boolean;
  episodes: AdminCatalogEpisodeRecord[];
  episodesLoadError: string | null;
  rights: AdminSeriesRightsLoadState;
  schemaWarnings: string[];
}

export interface AdminCatalogSummaryCounts {
  totalSeries: number;
  productionSeries: number;
  legacySeries: number;
  totalEpisodes: number;
}

export type AdminCatalogLoadOutcome =
  | {
      status: 'loaded';
      series: AdminCatalogSeriesRecord[];
      counts: AdminCatalogSummaryCounts;
      loadedAtIso: string;
    }
  | {
      status: 'unauthorized';
      errorCode: 'ADMIN_SESSION_REQUIRED';
      errorDetail: string;
    }
  | {
      status: 'error';
      errorCode:
        | 'FIREBASE_NOT_CONFIGURED'
        | 'SERIES_PERMISSION_DENIED'
        | 'SERIES_READ_TIMEOUT'
        | 'SERIES_READ_ERROR';
      errorDetail: string;
    };
