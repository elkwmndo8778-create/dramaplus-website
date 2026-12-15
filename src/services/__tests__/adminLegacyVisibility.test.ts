import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';
import { SAMPLE_CATALOG } from '../../data/catalog';
import { AdminAuthUserSnapshot, VerifiedAdminProfile } from '../../types/adminAuth';
import {
  ServerDocSnapshot,
  ServerDocumentReader,
  verifyAdminSessionWithReader,
} from '../adminAuthService';
import {
  AdminCatalogReader,
  LEGACY_DEMO_EPISODE_ID,
  LEGACY_DEMO_SERIES_ID,
  LEGACY_DEMO_SERIES_TIMESTAMP_MS,
  filterPublicCatalogSeries,
  isLegacyDemoEpisode,
  isLegacyDemoSeries,
  loadAdminSeriesCatalogWithReader,
  parseEpisodeLockMetadata,
} from '../adminCatalogService';

function createPrimaryOwnerProfile(): VerifiedAdminProfile {
  return {
    uid: 'owner-uid-1',
    email: 'owner@dramaplusapp.com',
    role: 'owner',
    accessLevel: 'primary_owner',
    isOwner: true,
    isPrimaryOwner: true,
    isSecondaryOwner: false,
    ownerGuardChecked: true,
    verifiedAtIso: '2026-12-15T00:00:00.000Z',
  };
}

function createStandardAdminProfile(): VerifiedAdminProfile {
  return {
    uid: 'admin-uid-2',
    email: 'admin@dramaplusapp.com',
    role: 'admin',
    accessLevel: 'admin',
    isOwner: false,
    isPrimaryOwner: false,
    isSecondaryOwner: false,
    ownerGuardChecked: false,
    verifiedAtIso: '2026-12-15T00:00:00.000Z',
  };
}

function createSampleAuthUser(uid: string): AdminAuthUserSnapshot {
  return {
    uid,
    email: `${uid}@example.com`,
    emailVerified: true,
    providerIds: ['google.com'],
  };
}

function createFixtureCatalogReader() {
  const operationsLog: string[] = [];

  const reader: AdminCatalogReader = {
    async listSeries() {
      operationsLog.push('READ:series');
      return [
        {
          id: LEGACY_DEMO_SERIES_ID,
          data: {
            seriesId: LEGACY_DEMO_SERIES_ID,
            title: 'الظل القرمزي (Legacy)',
            description: 'مسلسل تجريبي محفوظ للإدارة فقط.',
            category: 'drama',
            isFeatured: false,
            isExclusive: false,
            isPublished: true,
            publicationStatus: 'published',
            publicCatalogEligible: true,
            rightsExpireAtEpochMs: 9_999_999_999_999,
            rightsHolder: 'Drama Plus Internal Demo Rights',
            licenseType: 'original',
            totalEpisodesCount: 2,
            publishedEpisodesCount: 2,
            publishedToAudienceEpisodesCount: 2,
            lastPublishedBatchIndex: 1,
            totalPublishBatches: 1,
            updatedAtEpochMs: LEGACY_DEMO_SERIES_TIMESTAMP_MS,
            updatedByUid: 'owner-uid-1',
          },
        },
        {
          id: 'series_live_production_01',
          data: {
            seriesId: 'series_live_production_01',
            title: 'ليالي الخليج',
            description: 'مسلسل إنتاجي معتمد للكتالوج العام.',
            category: 'thriller',
            isFeatured: true,
            isExclusive: true,
            isPublished: true,
            publicationStatus: 'published',
            publicCatalogEligible: true,
            rightsExpireAtEpochMs: 9_999_999_999_999,
            rightsHolder: 'Drama Plus Productions',
            licenseType: 'exclusive_license',
            totalEpisodesCount: 1,
            publishedEpisodesCount: 1,
            publishedToAudienceEpisodesCount: 1,
            lastPublishedBatchIndex: 1,
            totalPublishBatches: 1,
            updatedAtEpochMs: 1_800_000_000_000,
            updatedByUid: 'owner-uid-1',
          },
        },
      ];
    },

    async listEpisodes(seriesId: string) {
      operationsLog.push(`READ:series/${seriesId}/episodes`);
      if (seriesId === LEGACY_DEMO_SERIES_ID) {
        return [
          {
            id: LEGACY_DEMO_EPISODE_ID,
            data: {
              episodeId: LEGACY_DEMO_EPISODE_ID,
              seriesId: LEGACY_DEMO_SERIES_ID,
              episodeNumber: 5,
              title: 'الحلقة الخامسة التجريبية',
              synopsis: 'حلقة تجريبية مرتبطة بالمسلسل القديم.',
              durationLabel: '03:30',
              durationSeconds: 210,
              videoUrl: 'https://res.cloudinary.com/demo/video/upload/ep5.mp4',
              isPublished: true,
              seriesIsPublished: true,
              isLockedByDefault: false,
              unlockCostCoins: 0,
              updatedAtEpochMs: LEGACY_DEMO_SERIES_TIMESTAMP_MS,
              updatedByUid: 'owner-uid-1',
            },
          },
          {
            id: 'series_crimson_shadow_ep_1',
            data: {
              episodeId: 'series_crimson_shadow_ep_1',
              seriesId: LEGACY_DEMO_SERIES_ID,
              episodeNumber: 1,
              title: 'الحلقة الأولى',
              synopsis: 'بداية السلسلة التجريبية.',
              durationLabel: '02:15',
              durationSeconds: 135,
              videoUrl: 'https://res.cloudinary.com/demo/video/upload/ep1.mp4',
              isPublished: true,
              seriesIsPublished: true,
              isLockedByDefault: true,
              unlockCostCoins: 50,
              updatedAtEpochMs: LEGACY_DEMO_SERIES_TIMESTAMP_MS,
              updatedByUid: 'owner-uid-1',
            },
          },
        ];
      }
      return [
        {
          id: 'prod_ep_1',
          data: {
            episodeId: 'prod_ep_1',
            seriesId,
            episodeNumber: 1,
            title: 'الحلقة 1',
            synopsis: 'حلقة إنتاجية منشورة.',
            durationLabel: '02:00',
            durationSeconds: 120,
            videoUrl: 'https://res.cloudinary.com/demo/video/upload/prod1.mp4',
            isPublished: true,
            seriesIsPublished: true,
            isLockedByDefault: false,
            unlockCostCoins: 0,
            updatedAtEpochMs: 1_800_000_000_000,
            updatedByUid: 'owner-uid-1',
          },
        },
      ];
    },

    async getSeriesRights(seriesId: string) {
      operationsLog.push(`READ:series_rights/${seriesId}`);
      if (seriesId === LEGACY_DEMO_SERIES_ID) {
        return {
          exists: true,
          data: {
            seriesId: LEGACY_DEMO_SERIES_ID,
            rightsHolder: 'Drama Plus Internal Demo Rights',
            licenseType: 'original',
            contractReferenceNumber: 'LEGACY-DEMO-001',
            contractSummaryAndTerms: 'Internal preserved demo rights record.',
            authorizedRegions: 'KW',
            licenseValidFromEpochMs: 1_700_000_000_000,
            licenseExpiresAtEpochMs: null,
            verifiedByUid: 'owner-uid-1',
            updatedAtEpochMs: LEGACY_DEMO_SERIES_TIMESTAMP_MS,
          },
        };
      }
      return { exists: false, data: undefined };
    },
  };

  return { reader, operationsLog };
}

test('Non-admin users are denied access and cannot load Admin Catalog (Fail Closed)', async () => {
  const docMap: Record<string, ServerDocSnapshot> = {
    'admins/regular-user': { exists: false, data: undefined },
  };
  const authReader: ServerDocumentReader = {
    async readDoc(col, id) {
      return docMap[`${col}/${id}`] ?? { exists: false, data: undefined };
    },
  };

  const authOutcome = await verifyAdminSessionWithReader(
    createSampleAuthUser('regular-user'),
    authReader
  );
  assert.equal(authOutcome.status, 'denied');
  if (authOutcome.status === 'denied') {
    assert.equal(authOutcome.denialReason, 'ADMIN_DOC_NOT_FOUND');
  }

  const { reader, operationsLog } = createFixtureCatalogReader();
  const catalogOutcome = await loadAdminSeriesCatalogWithReader(null, reader);
  assert.equal(catalogOutcome.status, 'unauthorized');
  assert.equal(operationsLog.length, 0, 'Must perform ZERO Firestore reads when unauthorized');
});

test('Moderator, disabled admin, and suspended admin are strictly denied (Fail Closed)', async () => {
  const cases: Array<{
    uid: string;
    docs: Record<string, ServerDocSnapshot>;
    expectedReason: string;
  }> = [
    {
      uid: 'mod-user',
      docs: {
        'admins/mod-user': {
          exists: true,
          data: { uid: 'mod-user', enabled: true, role: 'moderator' },
        },
      },
      expectedReason: 'ADMIN_ROLE_NOT_ALLOWED',
    },
    {
      uid: 'disabled-admin',
      docs: {
        'admins/disabled-admin': {
          exists: true,
          data: { uid: 'disabled-admin', enabled: false, role: 'admin' },
        },
      },
      expectedReason: 'ADMIN_DISABLED',
    },
    {
      uid: 'suspended-admin',
      docs: {
        'admins/suspended-admin': {
          exists: true,
          data: { uid: 'suspended-admin', enabled: true, role: 'admin' },
        },
        'managed_users/suspended-admin': {
          exists: true,
          data: { isSuspended: true },
        },
      },
      expectedReason: 'USER_SUSPENDED',
    },
  ];

  for (const tc of cases) {
    const reader: ServerDocumentReader = {
      async readDoc(col, id) {
        return tc.docs[`${col}/${id}`] ?? { exists: false, data: undefined };
      },
    };
    const outcome = await verifyAdminSessionWithReader(
      createSampleAuthUser(tc.uid),
      reader
    );
    assert.equal(outcome.status, 'denied');
    if (outcome.status === 'denied') {
      assert.equal(outcome.denialReason, tc.expectedReason);
    }
  }
});

test('Permission verification errors always Fail Closed (never grant access)', async () => {
  const failingReader: ServerDocumentReader = {
    async readDoc(col) {
      if (col === 'admins') {
        throw Object.assign(new Error('Missing or insufficient permissions'), {
          code: 'permission-denied',
        });
      }
      return { exists: false, data: undefined };
    },
  };

  const outcome = await verifyAdminSessionWithReader(
    createSampleAuthUser('owner-uid-1'),
    failingReader
  );
  assert.equal(outcome.status, 'verificationError');
  if (outcome.status === 'verificationError') {
    assert.equal(outcome.errorCode, 'ADMINS_PERMISSION_DENIED');
  }

  // Managed user read failure must NEVER be treated as "not suspended"
  const managedReadFailureReader: ServerDocumentReader = {
    async readDoc(col, id) {
      if (col === 'admins' && id === 'admin-uid-2') {
        return {
          exists: true,
          data: { uid: 'admin-uid-2', enabled: true, role: 'admin' },
        };
      }
      throw new Error('Network disconnected');
    },
  };
  const managedOutcome = await verifyAdminSessionWithReader(
    createSampleAuthUser('admin-uid-2'),
    managedReadFailureReader
  );
  assert.equal(managedOutcome.status, 'verificationError');
  if (managedOutcome.status === 'verificationError') {
    assert.equal(managedOutcome.errorCode, 'MANAGED_USER_READ_ERROR');
  }
});

test('Primary Owner Admin Catalog displays series_crimson_shadow, its episodes, Legacy/Demo flag, and preserved series_rights', async () => {
  const { reader, operationsLog } = createFixtureCatalogReader();
  const outcome = await loadAdminSeriesCatalogWithReader(
    createPrimaryOwnerProfile(),
    reader
  );

  assert.equal(outcome.status, 'loaded');
  if (outcome.status !== 'loaded') return;

  assert.equal(outcome.counts.totalSeries, 2);
  assert.equal(outcome.counts.legacySeries, 1);
  assert.equal(outcome.counts.productionSeries, 1);

  const legacySeries = outcome.series.find((s) => s.id === LEGACY_DEMO_SERIES_ID);
  assert.ok(legacySeries, 'series_crimson_shadow MUST appear in Admin Catalog');
  assert.equal(legacySeries.isLegacyDemo, true);
  assert.equal(legacySeries.legacyTimestampMatched, true);

  // Episodes must be sorted ascending and include LEGACY_DEMO_EPISODE_ID
  assert.equal(legacySeries.episodes.length, 2);
  assert.equal(legacySeries.episodes[0].episodeNumber, 1);
  assert.equal(legacySeries.episodes[1].id, LEGACY_DEMO_EPISODE_ID);
  assert.equal(legacySeries.episodes[1].isLegacyDemo, true);
  assert.equal(legacySeries.episodes[0].lockMetadataStatus, 'EXPLICIT_LOCKED');
  assert.equal(legacySeries.episodes[1].lockMetadataStatus, 'EXPLICIT_UNLOCKED');

  // Preserved series_rights must be loaded read-only for Primary Owner
  assert.equal(legacySeries.rights.status, 'loaded');
  if (legacySeries.rights.status === 'loaded') {
    assert.equal(legacySeries.rights.record.contractReferenceNumber, 'LEGACY-DEMO-001');
    assert.equal(legacySeries.rights.record.licenseExpiresAtEpochMs, null);
  }

  // Strictly READ operations only
  assert.ok(
    operationsLog.every((op) => op.startsWith('READ:')),
    `Unexpected non-read operation detected: ${operationsLog.join(', ')}`
  );
});

test('Standard active Admin sees series_crimson_shadow in Admin Catalog without querying series_rights', async () => {
  const { reader, operationsLog } = createFixtureCatalogReader();
  const outcome = await loadAdminSeriesCatalogWithReader(
    createStandardAdminProfile(),
    reader
  );

  assert.equal(outcome.status, 'loaded');
  if (outcome.status !== 'loaded') return;

  const legacySeries = outcome.series.find((s) => s.id === LEGACY_DEMO_SERIES_ID);
  assert.ok(legacySeries, 'Active admin must see series_crimson_shadow in Admin Catalog');
  assert.equal(legacySeries.isLegacyDemo, true);
  assert.equal(legacySeries.episodes.length, 2);
  assert.equal(legacySeries.rights.status, 'restricted_non_primary_owner');

  assert.equal(
    operationsLog.some((op) => op.includes('series_rights')),
    false,
    'Non-primary-owner admin must NOT attempt to read series_rights'
  );
});

test('series_crimson_shadow and its episodes NEVER appear in Public Catalog', async () => {
  // 1. Static website Public Catalog (SAMPLE_CATALOG) contains zero Legacy records
  assert.equal(
    SAMPLE_CATALOG.some(
      (s) =>
        isLegacyDemoSeries(s.id) ||
        s.episodes.some((ep) => isLegacyDemoEpisode(ep.id, s.id))
    ),
    false,
    'Public SAMPLE_CATALOG must never contain series_crimson_shadow or legacy episodes'
  );

  // 2. Public Catalog Firestore filter strictly excludes series_crimson_shadow even when published
  const { reader } = createFixtureCatalogReader();
  const adminOutcome = await loadAdminSeriesCatalogWithReader(
    createPrimaryOwnerProfile(),
    reader
  );
  assert.equal(adminOutcome.status, 'loaded');
  if (adminOutcome.status !== 'loaded') return;

  const publicFiltered = filterPublicCatalogSeries(adminOutcome.series, 1_800_000_000_001);
  assert.equal(
    publicFiltered.some((s) => s.id === LEGACY_DEMO_SERIES_ID),
    false,
    'Public Catalog filter MUST exclude series_crimson_shadow even when marked published'
  );
  assert.equal(publicFiltered.length, 1);
  assert.equal(publicFiltered[0].id, 'series_live_production_01');
});

test('Episode lock metadata parser enforces Fail Closed on contradictory combinations', () => {
  assert.equal(
    parseEpisodeLockMetadata({ isLockedByDefault: false, unlockCostCoins: 0 }).status,
    'EXPLICIT_UNLOCKED'
  );
  assert.equal(
    parseEpisodeLockMetadata({ isLockedByDefault: true, unlockCostCoins: 25 }).status,
    'EXPLICIT_LOCKED'
  );
  assert.equal(
    parseEpisodeLockMetadata({ isLockedByDefault: false, unlockCostCoins: 50 }).status,
    'INVALID_OR_MISSING_LOCK_METADATA'
  );
  assert.equal(
    parseEpisodeLockMetadata({ isLockedByDefault: true, unlockCostCoins: 0 }).status,
    'INVALID_OR_MISSING_LOCK_METADATA'
  );
  assert.equal(
    parseEpisodeLockMetadata({}).status,
    'INVALID_OR_MISSING_LOCK_METADATA'
  );
});

test('Zero Firestore write, delete, batch, or auto-purge APIs exist in Admin services', () => {
  const serviceFiles = [
    path.resolve(process.cwd(), 'src/services/adminCatalogService.ts'),
    path.resolve(process.cwd(), 'src/services/adminAuthService.ts'),
    path.resolve(process.cwd(), 'src/components/AdminSeriesCatalogSection.tsx'),
    path.resolve(process.cwd(), 'src/pages/AdminPortalPage.tsx'),
  ];

  const forbiddenWriteTokens = [
    /\bsetDoc\b/,
    /\bupdateDoc\b/,
    /\bdeleteDoc\b/,
    /\baddDoc\b/,
    /\bwriteBatch\b/,
    /\brunTransaction\b/,
    /\bpurgeLegacyDemo/,
  ];

  for (const filePath of serviceFiles) {
    const content = fs.readFileSync(filePath, 'utf8');
    for (const pattern of forbiddenWriteTokens) {
      assert.equal(
        pattern.test(content),
        false,
        `Forbidden Firestore write/purge symbol ${pattern} found in ${filePath}`
      );
    }
  }
});
