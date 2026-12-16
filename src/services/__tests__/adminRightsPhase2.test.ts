import assert from 'node:assert/strict';
import test from 'node:test';
import React from 'react';
import { renderToString } from 'react-dom/server';
import {
  AdminSeriesRightsPanel,
  RIGHTS_LICENSE_STATUS_META,
} from '../../components/AdminSeriesCatalogSection';
import { VerifiedAdminProfile } from '../../types/adminAuth';
import {
  ALLOWED_LICENSE_TYPES,
  ALLOWED_SERIES_RIGHTS_KEYS,
  AdminCatalogReader,
  REQUIRED_SERIES_RIGHTS_KEYS,
  loadAdminSeriesCatalogWithReader,
  parseAdminSeriesRightsDocument,
  validateAdminSeriesRightsDocument,
} from '../adminCatalogService';

const BASE_NOW_MS = 1_800_000_000_000;
const VALID_SHA256 =
  'a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90';

function createPrimaryOwnerProfile(): VerifiedAdminProfile {
  return {
    uid: 'owner-uid-primary',
    email: 'owner@dramaplusapp.com',
    role: 'owner',
    accessLevel: 'primary_owner',
    isOwner: true,
    isPrimaryOwner: true,
    isSecondaryOwner: false,
    ownerGuardChecked: true,
    verifiedAtIso: '2026-12-16T00:00:00.000Z',
  };
}

function createSecondaryOwnerProfile(): VerifiedAdminProfile {
  return {
    uid: 'owner-uid-secondary',
    email: 'secondary@dramaplusapp.com',
    role: 'owner',
    accessLevel: 'secondary_owner',
    isOwner: true,
    isPrimaryOwner: false,
    isSecondaryOwner: true,
    ownerGuardChecked: true,
    verifiedAtIso: '2026-12-16T00:00:00.000Z',
  };
}

function createStandardAdminProfile(): VerifiedAdminProfile {
  return {
    uid: 'admin-uid-std',
    email: 'admin@dramaplusapp.com',
    role: 'admin',
    accessLevel: 'admin',
    isOwner: false,
    isPrimaryOwner: false,
    isSecondaryOwner: false,
    ownerGuardChecked: false,
    verifiedAtIso: '2026-12-16T00:00:00.000Z',
  };
}

function createCompleteValidRightsData(
  overrides: Record<string, unknown> = {}
): Record<string, unknown> {
  return {
    seriesId: 'series_alpha_01',
    rightsHolder: 'Drama Plus Studios W.L.L.',
    licenseType: 'exclusive_license',
    contractReferenceNumber: 'DP-2026-EXC-001',
    contractSummaryAndTerms:
      'Exclusive GCC & MENA digital streaming rights for 24 months with full localization permissions.',
    authorizedRegions: 'KW, SA, AE, QA, BH, OM',
    licenseValidFromEpochMs: BASE_NOW_MS - 86_400_000,
    licenseExpiresAtEpochMs: BASE_NOW_MS + 30 * 86_400_000,
    contractDocumentSha256: VALID_SHA256,
    licensorContactEmail: 'legal@dramaplusstudios.example',
    internalNotes: 'Signed physical master archived in legal vault #4.',
    verifiedByUid: 'owner-uid-primary',
    updatedAtEpochMs: BASE_NOW_MS - 3_600_000,
    ...overrides,
  };
}

function createSeriesDoc(
  seriesId: string,
  overrides: Record<string, unknown> = {}
): { id: string; data: Record<string, unknown> } {
  return {
    id: seriesId,
    data: {
      seriesId,
      title: `مسلسل ${seriesId}`,
      description: 'وصف اختباري للمسلسل.',
      category: 'drama',
      isFeatured: false,
      isExclusive: true,
      isPublished: true,
      publicationStatus: 'published',
      publicCatalogEligible: true,
      rightsExpireAtEpochMs: BASE_NOW_MS + 30 * 86_400_000,
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 1,
      updatedAtEpochMs: BASE_NOW_MS - 1_000,
      ...overrides,
    },
  };
}

test('1. Complete series_rights document with all 13 fields validates cleanly and renders all 13 fields without fabrication', () => {
  assert.equal(ALLOWED_SERIES_RIGHTS_KEYS.length, 13);
  assert.equal(REQUIRED_SERIES_RIGHTS_KEYS.length, 9);
  assert.deepEqual([...ALLOWED_LICENSE_TYPES], [
    'original',
    'exclusive_license',
    'non_exclusive_license',
    'creative_commons',
    'public_domain',
  ]);

  const raw = createCompleteValidRightsData();
  const record = parseAdminSeriesRightsDocument('series_alpha_01', raw);
  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    raw,
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
      publicationStatus: 'published',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, true);
  assert.equal(validation.isSchemaValid, true);
  assert.equal(validation.hasMismatch, false);
  assert.equal(validation.licenseStatus, 'active');
  assert.deepEqual(validation.issues, []);
  assert.deepEqual(validation.mismatchWarnings, []);

  assert.equal(record.seriesId, 'series_alpha_01');
  assert.equal(record.rightsHolder, 'Drama Plus Studios W.L.L.');
  assert.equal(record.licenseType, 'exclusive_license');
  assert.equal(record.contractReferenceNumber, 'DP-2026-EXC-001');
  assert.equal(
    record.contractSummaryAndTerms,
    'Exclusive GCC & MENA digital streaming rights for 24 months with full localization permissions.'
  );
  assert.equal(record.authorizedRegions, 'KW, SA, AE, QA, BH, OM');
  assert.equal(record.licenseValidFromEpochMs, BASE_NOW_MS - 86_400_000);
  assert.equal(record.licenseExpiresAtEpochMs, BASE_NOW_MS + 30 * 86_400_000);
  assert.equal(record.contractDocumentSha256, VALID_SHA256);
  assert.equal(record.licensorContactEmail, 'legal@dramaplusstudios.example');
  assert.equal(
    record.internalNotes,
    'Signed physical master archived in legal vault #4.'
  );
  assert.equal(record.verifiedByUid, 'owner-uid-primary');
  assert.equal(record.updatedAtEpochMs, BASE_NOW_MS - 3_600_000);

  // Verify SSR UI renders all 13 fields for Primary Owner
  const htmlAr = renderToString(
    React.createElement(AdminSeriesRightsPanel, {
      seriesId: 'series_alpha_01',
      rights: { status: 'loaded', record, validation },
      profile: createPrimaryOwnerProfile(),
      lang: 'ar',
    })
  );

  for (const key of ALLOWED_SERIES_RIGHTS_KEYS) {
    assert.ok(
      htmlAr.includes(`data-rights-field="${key}"`),
      `Rendered panel must include field ${key}`
    );
  }
  assert.ok(htmlAr.includes(VALID_SHA256));
  assert.ok(htmlAr.includes('legal@dramaplusstudios.example'));
  assert.ok(htmlAr.includes('Signed physical master archived in legal vault #4.'));
  assert.ok(htmlAr.includes(RIGHTS_LICENSE_STATUS_META.active.ar));

  // Verify absent optional fields show "غير متوفر" / "Not provided" without fabrication
  const minimalRaw = createCompleteValidRightsData({
    licenseExpiresAtEpochMs: null,
    contractDocumentSha256: null,
    licensorContactEmail: null,
    internalNotes: null,
  });
  const minimalRecord = parseAdminSeriesRightsDocument('series_alpha_01', minimalRaw);
  const minimalValidation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    minimalRaw,
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
      publicationStatus: 'published',
    },
    BASE_NOW_MS
  );
  assert.equal(minimalRecord.contractDocumentSha256, null);
  assert.equal(minimalRecord.licensorContactEmail, null);
  assert.equal(minimalRecord.internalNotes, null);

  const minimalHtmlAr = renderToString(
    React.createElement(AdminSeriesRightsPanel, {
      seriesId: 'series_alpha_01',
      rights: { status: 'loaded', record: minimalRecord, validation: minimalValidation },
      profile: createPrimaryOwnerProfile(),
      lang: 'ar',
    })
  );
  const minimalHtmlEn = renderToString(
    React.createElement(AdminSeriesRightsPanel, {
      seriesId: 'series_alpha_01',
      rights: { status: 'loaded', record: minimalRecord, validation: minimalValidation },
      profile: createPrimaryOwnerProfile(),
      lang: 'en',
    })
  );
  assert.ok(minimalHtmlAr.includes('غير متوفر'));
  assert.ok(minimalHtmlEn.includes('Not provided'));
});

test('2. Missing required field fails validation with MISSING_REQUIRED_FIELD and invalid status', () => {
  const raw = createCompleteValidRightsData();
  delete raw.contractReferenceNumber;
  delete raw.verifiedByUid;

  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    raw,
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, false);
  assert.equal(validation.isSchemaValid, false);
  assert.equal(validation.licenseStatus, 'invalid');
  assert.deepEqual(validation.missingRequiredFields, [
    'contractReferenceNumber',
    'verifiedByUid',
  ]);
  assert.ok(
    validation.issues.some(
      (i) => i.code === 'MISSING_REQUIRED_FIELD' && i.field === 'contractReferenceNumber'
    )
  );
  assert.ok(
    validation.issues.some(
      (i) => i.code === 'MISSING_REQUIRED_FIELD' && i.field === 'verifiedByUid'
    )
  );
});

test('3. Unsupported licenseType fails validation with INVALID_LICENSE_TYPE', () => {
  const raw = createCompleteValidRightsData({
    licenseType: 'syndicated_broadcast_only',
  });

  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    raw,
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'syndicated_broadcast_only',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, false);
  assert.equal(validation.isSchemaValid, false);
  assert.equal(validation.licenseStatus, 'invalid');
  assert.ok(
    validation.issues.some(
      (i) => i.code === 'INVALID_LICENSE_TYPE' && i.field === 'licenseType'
    )
  );
});

test('4. licenseExpiresAtEpochMs before or equal to licenseValidFromEpochMs is rejected as invalid', () => {
  const validFrom = BASE_NOW_MS;

  const beforeValidation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      licenseValidFromEpochMs: validFrom,
      licenseExpiresAtEpochMs: validFrom - 10_000,
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(beforeValidation.isValid, false);
  assert.equal(beforeValidation.licenseStatus, 'invalid');
  assert.ok(
    beforeValidation.issues.some(
      (i) =>
        i.code === 'EXPIRY_NOT_AFTER_VALID_FROM' && i.field === 'licenseExpiresAtEpochMs'
    )
  );

  const equalValidation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      licenseValidFromEpochMs: validFrom,
      licenseExpiresAtEpochMs: validFrom,
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(equalValidation.isValid, false);
  assert.equal(equalValidation.licenseStatus, 'invalid');
  assert.ok(
    equalValidation.issues.some((i) => i.code === 'EXPIRY_NOT_AFTER_VALID_FROM')
  );
});

test('5. License with licenseValidFromEpochMs in the future classifies as not_started (لم يبدأ بعد)', () => {
  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      licenseValidFromEpochMs: BASE_NOW_MS + 86_400_000,
      licenseExpiresAtEpochMs: BASE_NOW_MS + 365 * 86_400_000,
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, true);
  assert.equal(validation.licenseStatus, 'not_started');
  assert.equal(RIGHTS_LICENSE_STATUS_META.not_started.ar, 'لم يبدأ بعد');
});

test('6. License currently within validFrom..expiresAt window classifies as active (ساري)', () => {
  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      licenseValidFromEpochMs: BASE_NOW_MS - 10_000,
      licenseExpiresAtEpochMs: BASE_NOW_MS + 10_000,
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, true);
  assert.equal(validation.licenseStatus, 'active');
  assert.equal(RIGHTS_LICENSE_STATUS_META.active.ar, 'ساري');
});

test('7. License with licenseExpiresAtEpochMs <= now classifies as expired (منتهي)', () => {
  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      licenseValidFromEpochMs: BASE_NOW_MS - 100_000,
      licenseExpiresAtEpochMs: BASE_NOW_MS - 1,
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, true);
  assert.equal(validation.licenseStatus, 'expired');
  assert.equal(RIGHTS_LICENSE_STATUS_META.expired.ar, 'منتهي');
});

test('8. Perpetual license (licenseExpiresAtEpochMs === null or omitted) is valid and classifies as perpetual (دائم بلا تاريخ انتهاء)', () => {
  const nullExpiryValidation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      licenseValidFromEpochMs: BASE_NOW_MS - 86_400_000,
      licenseExpiresAtEpochMs: null,
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(nullExpiryValidation.isValid, true);
  assert.equal(nullExpiryValidation.isSchemaValid, true);
  assert.deepEqual(nullExpiryValidation.issues, []);
  assert.equal(nullExpiryValidation.licenseStatus, 'perpetual');
  assert.equal(RIGHTS_LICENSE_STATUS_META.perpetual.ar, 'دائم بلا تاريخ انتهاء');

  const omittedExpiryRaw = createCompleteValidRightsData({
    licenseValidFromEpochMs: BASE_NOW_MS - 86_400_000,
  });
  delete omittedExpiryRaw.licenseExpiresAtEpochMs;

  const omittedValidation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    omittedExpiryRaw,
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(omittedValidation.isValid, true);
  assert.deepEqual(omittedValidation.issues, []);
  assert.equal(omittedValidation.licenseStatus, 'perpetual');
});

test('9. seriesId mismatch between rights document and parent series triggers SERIES_ID_MISMATCH', () => {
  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      seriesId: 'series_other_99',
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, false);
  assert.equal(validation.isSchemaValid, false);
  assert.equal(validation.hasMismatch, true);
  assert.equal(validation.licenseStatus, 'mismatch');
  assert.ok(
    validation.mismatchWarnings.some(
      (w) => w.code === 'SERIES_ID_MISMATCH' && w.field === 'seriesId'
    )
  );
});

test('10. rightsHolder or licenseType mismatch with parent series triggers mismatch warnings without auto-modifying data', () => {
  const raw = createCompleteValidRightsData({
    rightsHolder: 'Different Licensor Corp',
    licenseType: 'non_exclusive_license',
  });

  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    raw,
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
      publicationStatus: 'published',
    },
    BASE_NOW_MS
  );

  assert.equal(validation.isValid, false);
  assert.equal(validation.isSchemaValid, true);
  assert.equal(validation.hasMismatch, true);
  assert.equal(validation.licenseStatus, 'mismatch');
  assert.ok(
    validation.mismatchWarnings.some(
      (w) => w.code === 'RIGHTS_HOLDER_MISMATCH' && w.field === 'rightsHolder'
    )
  );
  assert.ok(
    validation.mismatchWarnings.some(
      (w) => w.code === 'LICENSE_TYPE_MISMATCH' && w.field === 'licenseType'
    )
  );

  // Confirm zero mutation of raw input object
  assert.equal(raw.rightsHolder, 'Different Licensor Corp');
  assert.equal(raw.licenseType, 'non_exclusive_license');
});

test('11. Non-Primary Owner (standard admin & secondary owner) never calls getSeriesRights and never sees internalNotes', async () => {
  const rightsCalls: string[] = [];
  const reader: AdminCatalogReader = {
    async listSeries() {
      return [createSeriesDoc('series_alpha_01')];
    },
    async listEpisodes() {
      return [];
    },
    async getSeriesRights(seriesId) {
      rightsCalls.push(seriesId);
      return { exists: true, data: createCompleteValidRightsData() };
    },
  };

  for (const nonPrimaryProfile of [
    createStandardAdminProfile(),
    createSecondaryOwnerProfile(),
  ]) {
    const outcome = await loadAdminSeriesCatalogWithReader(
      nonPrimaryProfile,
      reader,
      BASE_NOW_MS
    );
    assert.equal(outcome.status, 'loaded');
    if (outcome.status !== 'loaded') return;
    assert.equal(outcome.series[0].rights.status, 'restricted_non_primary_owner');
  }

  assert.equal(
    rightsCalls.length,
    0,
    'Non-primary owners must trigger ZERO calls to getSeriesRights'
  );

  // Defense-in-depth UI test: even if loaded rights were passed to panel, internalNotes is hidden when !isPrimaryOwner
  const raw = createCompleteValidRightsData();
  const record = parseAdminSeriesRightsDocument('series_alpha_01', raw);
  const validation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    raw,
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );
  const nonPrimaryHtml = renderToString(
    React.createElement(AdminSeriesRightsPanel, {
      seriesId: 'series_alpha_01',
      rights: { status: 'loaded', record, validation },
      profile: createSecondaryOwnerProfile(),
      lang: 'ar',
    })
  );
  assert.equal(
    nonPrimaryHtml.includes('Signed physical master archived in legal vault #4.'),
    false,
    'internalNotes must NEVER render for non-Primary Owner'
  );
  assert.equal(nonPrimaryHtml.includes('data-testid="rights-internal-notes"'), false);
});

test('12. Per-series parallel loading (Promise.all) runs episodes & rights concurrently and isolates failures across series', async () => {
  const events: string[] = [];

  const reader: AdminCatalogReader = {
    async listSeries() {
      return [
        createSeriesDoc('series_ok_01'),
        createSeriesDoc('series_ep_fail_02'),
        createSeriesDoc('series_rights_fail_03'),
      ];
    },
    async listEpisodes(seriesId) {
      events.push(`start:episodes:${seriesId}`);
      await new Promise((resolve) => setTimeout(resolve, 15));
      events.push(`end:episodes:${seriesId}`);
      if (seriesId === 'series_ep_fail_02') {
        throw Object.assign(new Error('Simulated episodes network timeout'), {
          code: 'unavailable',
        });
      }
      return [
        {
          id: `${seriesId}_ep_1`,
          data: {
            episodeId: `${seriesId}_ep_1`,
            seriesId,
            episodeNumber: 1,
            title: 'الحلقة 1',
            synopsis: 'ملخص الحلقة',
            durationLabel: '02:00',
            durationSeconds: 120,
            videoUrl: 'https://example.com/ep1.mp4',
            isPublished: true,
            seriesIsPublished: true,
            isLockedByDefault: false,
            unlockCostCoins: 0,
            updatedAtEpochMs: BASE_NOW_MS,
          },
        },
      ];
    },
    async getSeriesRights(seriesId) {
      events.push(`start:rights:${seriesId}`);
      await new Promise((resolve) => setTimeout(resolve, 15));
      events.push(`end:rights:${seriesId}`);
      if (seriesId === 'series_rights_fail_03') {
        throw Object.assign(new Error('Simulated rights permission error'), {
          code: 'permission-denied',
        });
      }
      return {
        exists: true,
        data: createCompleteValidRightsData({ seriesId }),
      };
    },
  };

  const outcome = await loadAdminSeriesCatalogWithReader(
    createPrimaryOwnerProfile(),
    reader,
    BASE_NOW_MS
  );

  assert.equal(outcome.status, 'loaded');
  if (outcome.status !== 'loaded') return;

  // All 3 series loaded despite partial errors
  assert.equal(outcome.series.length, 3);

  const okSeries = outcome.series.find((s) => s.id === 'series_ok_01');
  const epFailSeries = outcome.series.find((s) => s.id === 'series_ep_fail_02');
  const rightsFailSeries = outcome.series.find((s) => s.id === 'series_rights_fail_03');

  assert.ok(okSeries);
  assert.equal(okSeries.episodes.length, 1);
  assert.equal(okSeries.episodesLoadError, null);
  assert.equal(okSeries.rights.status, 'loaded');
  if (okSeries.rights.status === 'loaded') {
    assert.equal(okSeries.rights.validation.licenseStatus, 'active');
  }

  // Series with episodes error still loaded its series_rights cleanly
  assert.ok(epFailSeries);
  assert.equal(epFailSeries.episodes.length, 0);
  assert.ok(epFailSeries.episodesLoadError?.includes('Simulated episodes network timeout'));
  assert.equal(epFailSeries.rights.status, 'loaded');

  // Series with rights error still loaded its episodes cleanly
  assert.ok(rightsFailSeries);
  assert.equal(rightsFailSeries.episodes.length, 1);
  assert.equal(rightsFailSeries.episodesLoadError, null);
  assert.equal(rightsFailSeries.rights.status, 'error');
  if (rightsFailSeries.rights.status === 'error') {
    assert.equal(rightsFailSeries.rights.errorCode, 'permission-denied');
  }

  // Verify concurrency: start:rights:series_ok_01 MUST begin before end:episodes:series_ok_01
  const startRightsIdx = events.indexOf('start:rights:series_ok_01');
  const endEpisodesIdx = events.indexOf('end:episodes:series_ok_01');
  assert.ok(
    startRightsIdx !== -1 && endEpisodesIdx !== -1 && startRightsIdx < endEpisodesIdx,
    `Expected parallel Promise.all execution for episodes & rights, got order: ${events.join(', ')}`
  );
});

test('13. Optional field format rules (SHA-256 hex, email length, unexpected extra keys) match firestore.rules', () => {
  const badShaValidation = validateAdminSeriesRightsDocument(
    'series_alpha_01',
    createCompleteValidRightsData({
      contractDocumentSha256: 'not-a-valid-sha256',
      licensorContactEmail: 'a@',
      unexpectedField: 'should-fail',
    }),
    {
      rightsHolder: 'Drama Plus Studios W.L.L.',
      licenseType: 'exclusive_license',
    },
    BASE_NOW_MS
  );

  assert.equal(badShaValidation.isValid, false);
  assert.equal(badShaValidation.licenseStatus, 'invalid');
  assert.ok(badShaValidation.issues.some((i) => i.code === 'INVALID_SHA256_HEX'));
  assert.ok(badShaValidation.issues.some((i) => i.code === 'INVALID_CONTACT_EMAIL'));
  assert.ok(badShaValidation.issues.some((i) => i.code === 'UNEXPECTED_FIELD'));
  assert.deepEqual(badShaValidation.unexpectedFields, ['unexpectedField']);
});
