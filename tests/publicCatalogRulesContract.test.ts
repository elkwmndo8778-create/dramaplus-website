import test from 'node:test';
import assert from 'node:assert/strict';
import {
  filterPublicCatalogSeries,
  isSeriesAllowedInPublicCatalog,
} from '../src/services/adminCatalogService';

const NOW = 1_800_000_000_000;

type PublicSeriesGuardInput = Parameters<typeof isSeriesAllowedInPublicCatalog>[0];

function series(overrides: Partial<PublicSeriesGuardInput> = {}): PublicSeriesGuardInput {
  return {
    id: 'series_verified_01',
    seriesId: 'series_verified_01',
    isLegacyDemo: false,
    isPublished: true,
    publicCatalogEligible: true,
    publicationStatus: 'published',
    rightsExpireAtEpochMs: NOW + 86_400_000,
    publishedEpisodesCount: 3,
    publishedToAudienceEpisodesCount: 3,
    ...overrides,
  };
}

test('allows a fully eligible published series with active rights', () => {
  assert.equal(isSeriesAllowedInPublicCatalog(series(), NOW), true);
});

test('rejects a series when its rights expire at or before the evaluation time', () => {
  assert.equal(isSeriesAllowedInPublicCatalog(series({ rightsExpireAtEpochMs: NOW }), NOW), false);
  assert.equal(isSeriesAllowedInPublicCatalog(series({ rightsExpireAtEpochMs: NOW - 1 }), NOW), false);
});

test('rejects drafts and records without the server publication seal', () => {
  assert.equal(isSeriesAllowedInPublicCatalog(series({ publicationStatus: 'draft' }), NOW), false);
  assert.equal(isSeriesAllowedInPublicCatalog(series({ isPublished: false }), NOW), false);
  assert.equal(isSeriesAllowedInPublicCatalog(series({ publicCatalogEligible: false }), NOW), false);
});

test('rejects records with no audience-published episodes or mismatched counters', () => {
  assert.equal(isSeriesAllowedInPublicCatalog(series({ publishedEpisodesCount: 0, publishedToAudienceEpisodesCount: 0 }), NOW), false);
  assert.equal(isSeriesAllowedInPublicCatalog(series({ publishedEpisodesCount: 3, publishedToAudienceEpisodesCount: 2 }), NOW), false);
});

test('rejects legacy demo content even when publication fields appear eligible', () => {
  assert.equal(isSeriesAllowedInPublicCatalog(series({
    id: 'series_crimson_shadow',
    seriesId: 'series_crimson_shadow',
    isLegacyDemo: true,
  }), NOW), false);
});

test('filters a mixed catalog without mutating the source array', () => {
  const valid = series();
  const expired = series({ id: 'expired', seriesId: 'expired', rightsExpireAtEpochMs: NOW - 1 });
  const draft = series({ id: 'draft', seriesId: 'draft', publicationStatus: 'draft' });
  const input = [valid, expired, draft];

  const result = filterPublicCatalogSeries(input, NOW);

  assert.deepEqual(result, [valid]);
  assert.equal(input.length, 3);
});


test('admin publication controls remain disabled until production Firestore rules are independently verified', async () => {
  const { readFileSync } = await import('node:fs');
  const { resolve } = await import('node:path');
  const source = readFileSync(
    resolve(process.cwd(), 'src/components/AdminContentManagementSection.tsx'),
    'utf8',
  );

  assert.match(source, /const PUBLICATION_CONTROLS_ENABLED = false;/);
  assert.match(
    source,
    /disabled=\{busy \|\| !PUBLICATION_CONTROLS_ENABLED\} onClick=\{\(\) => void run\(\(\) => publishAdminSeries/,
  );
  assert.match(
    source,
    /disabled=\{busy \|\| !PUBLICATION_CONTROLS_ENABLED\} onClick=\{\(\) => void run\(\(\) => unpublishAdminSeries/,
  );
  assert.match(source, /deployed production Firestore rules are independently verified/i);
});
