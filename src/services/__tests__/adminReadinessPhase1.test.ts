import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';
import React from 'react';
import { renderToString } from 'react-dom/server';
import AdminPortalPage from '../../pages/AdminPortalPage';
import { VerifiedAdminProfile } from '../../types/adminAuth';
import { parseAdminEnabled } from '../adminVerificationLogic';
import {
  AdminCatalogReader,
  OPTIONAL_SERIES_LIFECYCLE_KEYS,
  REQUIRED_DRAFT_SERIES_KEYS,
  REQUIRED_PUBLISHED_SERIES_KEYS,
  loadAdminSeriesCatalogWithReader,
  parseAdminSeriesDocument,
  resolveAdminCatalogEmptyState,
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
    verifiedAtIso: '2026-12-16T00:00:00.000Z',
  };
}

test('Empty Firestore catalog returns loaded (not error) and distinguishes database_empty from filter_empty', async () => {
  const ops: string[] = [];
  const emptyReader: AdminCatalogReader = {
    async listSeries() {
      ops.push('READ:series');
      return [];
    },
    async listEpisodes(seriesId) {
      ops.push(`READ:episodes:${seriesId}`);
      return [];
    },
    async getSeriesRights(seriesId) {
      ops.push(`READ:rights:${seriesId}`);
      return { exists: false, data: undefined };
    },
  };

  const outcome = await loadAdminSeriesCatalogWithReader(
    createPrimaryOwnerProfile(),
    emptyReader
  );

  assert.equal(outcome.status, 'loaded');
  if (outcome.status !== 'loaded') return;

  assert.deepEqual(outcome.counts, {
    totalSeries: 0,
    productionSeries: 0,
    legacySeries: 0,
    totalEpisodes: 0,
  });
  assert.deepEqual(ops, ['READ:series']);

  assert.equal(resolveAdminCatalogEmptyState(0, 0), 'database_empty');
  assert.equal(resolveAdminCatalogEmptyState(3, 0), 'filter_empty');
  assert.equal(resolveAdminCatalogEmptyState(3, 1), 'has_items');

  const sectionSrc = fs.readFileSync(
    path.resolve(process.cwd(), 'src/components/AdminSeriesCatalogSection.tsx'),
    'utf8'
  );
  assert.ok(sectionSrc.includes('admin-catalog-empty-db'));
  assert.ok(sectionSrc.includes('admin-catalog-empty-filter'));
  assert.ok(sectionSrc.includes('الاتصال بـ Firestore سليم'));
  assert.ok(sectionSrc.includes('لا توجد مسلسلات مطابقة للفلتر المحدد حالياً.'));
});

test('Valid minimal draft series produces zero schemaWarnings (optional/publish keys excluded from REQUIRED_DRAFT_SERIES_KEYS)', () => {
  const optionalKeysThatMustNotBlockDraft = [
    'lastPublishedBatchIndex',
    'totalPublishBatches',
    'lastMutatedEpisodeId',
    'updatedByUid',
    'publicCatalogEligible',
    'rightsExpireAtEpochMs',
    'rightsHolder',
    'licenseType',
  ];

  for (const key of optionalKeysThatMustNotBlockDraft) {
    assert.equal(
      (REQUIRED_DRAFT_SERIES_KEYS as readonly string[]).includes(key),
      false,
      `${key} must NOT be required on initial draft series`
    );
  }
  assert.ok(
    (OPTIONAL_SERIES_LIFECYCLE_KEYS as readonly string[]).includes('lastPublishedBatchIndex')
  );
  assert.ok(
    (REQUIRED_PUBLISHED_SERIES_KEYS as readonly string[]).includes('publicCatalogEligible')
  );

  const validMinimalDraftData: Record<string, unknown> = {
    seriesId: 'series_first_draft_01',
    title: 'أول عمل درامي',
    description: 'وصف أول مسلسل مضاف كمسودة وفق قواعد Firestore.',
    category: 'drama',
    isFeatured: false,
    isExclusive: false,
    isPublished: false,
    publicationStatus: 'draft',
    totalEpisodesCount: 0,
    publishedEpisodesCount: 0,
    publishedToAudienceEpisodesCount: 0,
    updatedAtEpochMs: 1_800_000_000_000,
  };

  const parsedDraft = parseAdminSeriesDocument(
    'series_first_draft_01',
    validMinimalDraftData,
    [],
    null,
    { status: 'missing' }
  );

  assert.deepEqual(
    parsedDraft.schemaWarnings,
    [],
    `Valid draft series must not emit false-positive warnings: ${parsedDraft.schemaWarnings.join(', ')}`
  );
});

test('Schema warnings still fire when required draft, publishing, or published keys are missing', () => {
  const brokenDraft = parseAdminSeriesDocument(
    'series_broken_draft',
    {
      seriesId: 'series_broken_draft',
      publicationStatus: 'draft',
      isPublished: false,
    },
    [],
    null,
    { status: 'missing' }
  );
  assert.ok(
    brokenDraft.schemaWarnings.some((w) =>
      w.startsWith('MISSING_REQUIRED_DRAFT_KEYS:')
    )
  );

  const publishingWithoutRights = parseAdminSeriesDocument(
    'series_publishing_missing_rights',
    {
      seriesId: 'series_publishing_missing_rights',
      title: 'قيد النشر',
      description: 'وصف المسلسل',
      category: 'action',
      isFeatured: false,
      isExclusive: false,
      isPublished: false,
      publicationStatus: 'publishing',
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 1,
      updatedAtEpochMs: 1_800_000_000_000,
    },
    [],
    null,
    { status: 'missing' }
  );
  assert.ok(
    publishingWithoutRights.schemaWarnings.includes(
      'MISSING_REQUIRED_PUBLISHING_KEYS:rightsHolder,licenseType'
    )
  );

  const publishedMissingPublishKeys = parseAdminSeriesDocument(
    'series_published_incomplete',
    {
      seriesId: 'series_published_incomplete',
      title: 'منشور ناقص',
      description: 'وصف المسلسل',
      category: 'drama',
      isFeatured: false,
      isExclusive: false,
      isPublished: true,
      publicationStatus: 'published',
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 1,
      updatedAtEpochMs: 1_800_000_000_000,
    },
    [],
    null,
    { status: 'missing' }
  );
  assert.ok(
    publishedMissingPublishKeys.schemaWarnings.includes(
      'MISSING_REQUIRED_PUBLISHED_KEYS:publicCatalogEligible,rightsExpireAtEpochMs,rightsHolder,licenseType'
    )
  );

  const validPublished = parseAdminSeriesDocument(
    'series_published_valid',
    {
      seriesId: 'series_published_valid',
      title: 'منشور كامل',
      description: 'وصف المسلسل',
      category: 'drama',
      isFeatured: true,
      isExclusive: true,
      isPublished: true,
      publicationStatus: 'published',
      publicCatalogEligible: true,
      rightsExpireAtEpochMs: 9_999_999_999_999,
      rightsHolder: 'Drama Plus Productions',
      licenseType: 'original',
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 1,
      updatedAtEpochMs: 1_800_000_000_000,
    },
    [],
    null,
    { status: 'missing' }
  );
  assert.deepEqual(validPublished.schemaWarnings, []);
});

test('Admin portal contains bilingual content management while rendering no protected UI before verification', () => {
  const arHtml = renderToString(
    React.createElement(AdminPortalPage, { lang: 'ar', onBackToSite: () => {} })
  );
  const enHtml = renderToString(
    React.createElement(AdminPortalPage, { lang: 'en', onBackToSite: () => {} })
  );

  const portalSrc = fs.readFileSync(
    path.resolve(process.cwd(), 'src/pages/AdminPortalPage.tsx'),
    'utf8'
  );

  // The protected shell is source-verified; unauthenticated SSR must remain Fail-Closed.
  assert.ok(portalSrc.includes('التحقق الإداري + إدارة المحتوى'));
  assert.ok(portalSrc.includes('Verified Admin Access + Content Management'));
  assert.ok(portalSrc.includes('AdminContentManagementSection'));
  assert.equal(arHtml.includes('data-testid="admin-content-management"'), false);
  assert.equal(enHtml.includes('data-testid="admin-content-management"'), false);
  assert.equal(arHtml.includes('المالك الأساسي (Primary Owner)'), false);
  assert.equal(enHtml.includes('Primary Owner'), false);
});
test('parseAdminEnabled remains unchanged in this phase as instructed', () => {
  assert.equal(parseAdminEnabled(true), true);
  assert.equal(parseAdminEnabled('true'), true);
  assert.equal(parseAdminEnabled(1), true);
  assert.equal(parseAdminEnabled(false), false);
});
