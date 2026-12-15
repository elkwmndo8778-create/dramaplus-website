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

export interface AdminSeriesRightsRecord {
  seriesId: string;
  rightsHolder: string;
  licenseType: string;
  contractReferenceNumber: string;
  contractSummaryAndTerms: string;
  authorizedRegions: string;
  licenseValidFromEpochMs: number;
  licenseExpiresAtEpochMs: number | null;
  contractDocumentSha256: string | null;
  licensorContactEmail: string | null;
  internalNotes: string | null;
  verifiedByUid: string;
  updatedAtEpochMs: number;
}

export type AdminSeriesRightsLoadState =
  | { status: 'restricted_non_primary_owner' }
  | { status: 'missing' }
  | { status: 'loaded'; record: AdminSeriesRightsRecord }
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
