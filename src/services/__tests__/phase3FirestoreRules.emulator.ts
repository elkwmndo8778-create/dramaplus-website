import assert from 'node:assert/strict';
import { after, before, beforeEach, test } from 'node:test';
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  type RulesTestEnvironment,
} from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, writeBatch, type Firestore } from 'firebase/firestore';
import { readFile } from 'node:fs/promises';

const PROJECT_ID = 'drama-plus-phase3-emulator';
let env: RulesTestEnvironment;

const seriesDoc = (uid: string, extra: Record<string, unknown> = {}) => ({
  seriesId: 'series-1',
  title: 'Fixture Series',
  category: 'Drama',
  description: 'Emulator-only fixture',
  coverKey: 'fixture/cover',
  rating: 4.5,
  isFeatured: false,
  isExclusive: false,
  updatedByUid: uid,
  updatedAtEpochMs: 1_797_000_000_000,
  publicationStatus: 'draft',
  isPublished: false,
  publicCatalogEligible: false,
  releaseYear: 2026,
  cast: [],
  director: '',
  ageRating: 'PG',
  coverImageUrl: 'https://example.test/cover.jpg',
  rightsExpireAtEpochMs: 1_800_000_000_000,
  rightsHolder: 'Fixture Rights Holder',
  licenseType: 'non_exclusive_license',
  totalEpisodesCount: 0,
  publishedEpisodesCount: 0,
  publishedToAudienceEpisodesCount: 0,
  ...extra,
});

before(async () => {
  const rules = await readFile(new URL('../../../firestore.phase3-test.rules', import.meta.url), 'utf8');
  env = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules },
  });
});

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (context: { firestore: () => Firestore }) => {
    const db = context.firestore();
    await setDoc(doc(db, 'admins/owner-1'), { enabled: true, role: 'owner', isPrimaryOwner: true });
    await setDoc(doc(db, 'admins/owner-2'), { enabled: true, role: 'owner', isPrimaryOwner: false });
    await setDoc(doc(db, 'admins/admin-1'), { enabled: true, role: 'admin' });
    await setDoc(doc(db, 'admins/disabled-1'), { enabled: false, role: 'admin' });
    await setDoc(doc(db, 'app_config/owner_guard'), { primaryOwnerUid: 'owner-1' });
    await setDoc(doc(db, 'series_rights/series-1'), {
      seriesId: 'series-1',
      rightsHolder: 'Fixture Rights Holder',
      licenseType: 'non_exclusive_license',
      contractReferenceNumber: 'FIXTURE-001',
      contractSummaryAndTerms: 'Emulator-only fixture',
      authorizedRegions: 'MENA',
      licenseValidFromEpochMs: 1_700_000_000_000,
      licenseExpiresAtEpochMs: 1_900_000_000_000,
      updatedByUid: 'owner-1',
      updatedAtEpochMs: 1_797_000_000_000,
    });
  });
});

after(async () => {
  await env.cleanup();
});

test('unauthenticated clients cannot read series', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series/series-1'), seriesDoc('owner-1'));
  });
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'series/series-1')));
});

test('enabled admin can create a valid draft series', async () => {
  const db = env.authenticatedContext('admin-1').firestore();
  await assertSucceeds(setDoc(doc(db, 'series/series-1'), seriesDoc('admin-1')));
});

test('series exact schema rejects an unapproved extra field', async () => {
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(
    doc(db, 'series/series-1'),
    seriesDoc('admin-1', { unapprovedField: true }),
  ));
});

test('series path ID must equal embedded seriesId', async () => {
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(doc(db, 'series/other-id'), seriesDoc('admin-1')));
});

test('disabled admin cannot create series', async () => {
  const db = env.authenticatedContext('disabled-1').firestore();
  await assertFails(setDoc(doc(db, 'series/series-1'), seriesDoc('disabled-1')));
});

test('episode with contradictory free-lock metadata is denied', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series/series-1'), seriesDoc('owner-1'));
  });
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(doc(db, 'series/series-1/episodes/episode-1'), {
    episodeId: 'episode-1',
    seriesId: 'series-1',
    episodeNumber: 1,
    title: 'Episode',
    synopsis: '',
    durationLabel: '1 min',
    durationSeconds: 60,
    videoUrl: 'https://video.example.test/episode',
    isPublished: false,
    seriesIsPublished: false,
    isLockedByDefault: false,
    unlockCostCoins: 10,
    updatedByUid: 'admin-1',
    updatedAtEpochMs: 1_797_000_000_000,
  }));
});

test('rights are readable only by the independently verified Primary Owner', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series_rights/series-1'), {
      seriesId: 'series-1',
      rightsHolder: 'Fixture Rights Holder',
      licenseType: 'original',
      contractReferenceNumber: 'FIXTURE-001',
      contractSummaryAndTerms: 'Not a real contract',
      authorizedRegions: 'MENA',
      licenseValidFromEpochMs: 1_700_000_000_000,
      licenseExpiresAtEpochMs: 1_900_000_000_000,
      updatedByUid: 'owner-1',
      updatedAtEpochMs: 1_797_000_000_000,
    });
  });
  await assertSucceeds(getDoc(doc(env.authenticatedContext('owner-1').firestore(), 'series_rights/series-1')));
  await assertFails(getDoc(doc(env.authenticatedContext('owner-2').firestore(), 'series_rights/series-1')));
  await assertFails(getDoc(doc(env.authenticatedContext('admin-1').firestore(), 'series_rights/series-1')));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'series_rights/series-1')));
});

test('owner role and isPrimaryOwner flag cannot bypass a mismatched owner_guard', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series_rights/series-1'), { seriesId: 'series-1' });
    await setDoc(doc(context.firestore(), 'app_config/owner_guard'), { primaryOwnerUid: 'owner-2' });
  });
  await assertFails(getDoc(doc(env.authenticatedContext('owner-1').firestore(), 'series_rights/series-1')));
});


const episodeDoc = (uid: string, extra: Record<string, unknown> = {}) => ({
  episodeId: 'episode-1',
  seriesId: 'series-1',
  episodeNumber: 1,
  title: 'Episode 1',
  synopsis: '',
  durationLabel: '1 min',
  durationSeconds: 60,
  videoUrl: 'https://video.example.test/episode-1',
  isPublished: false,
  seriesIsPublished: false,
  isLockedByDefault: false,
  unlockCostCoins: 0,
  updatedByUid: uid,
  updatedAtEpochMs: 1_797_000_000_000,
  ...extra,
});

test('a new series cannot be created directly as published', async () => {
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(doc(db, 'series/series-1'), seriesDoc('admin-1', {
    publicationStatus: 'published',
    isPublished: true,
    publicCatalogEligible: true,
    publishedEpisodesCount: 1,
    publishedToAudienceEpisodesCount: 1,
    totalEpisodesCount: 1,
  })));
});

test('series cannot be published when the rights license is expired', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series/series-1'), seriesDoc('owner-1'));
    await setDoc(doc(context.firestore(), 'series_rights/series-1'), {
      seriesId: 'series-1',
      rightsHolder: 'Fixture Rights Holder',
      licenseType: 'non_exclusive_license',
      licenseValidFromEpochMs: 1_600_000_000_000,
      licenseExpiresAtEpochMs: 1_600_000_000_001,
    });
  });
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(doc(db, 'series/series-1'), seriesDoc('admin-1', {
    publicationStatus: 'published',
    isPublished: true,
    publicCatalogEligible: true,
    totalEpisodesCount: 1,
    publishedEpisodesCount: 1,
    publishedToAudienceEpisodesCount: 1,
  })));
});

test('published series cannot be moved back to draft', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series/series-1'), seriesDoc('owner-1', {
      publicationStatus: 'published',
      isPublished: true,
      publicCatalogEligible: true,
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 1,
    }));
  });
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(doc(db, 'series/series-1'), seriesDoc('admin-1')));
});

test('episode publication must match the parent series publication state', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series/series-1'), seriesDoc('owner-1'));
  });
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(doc(db, 'series/series-1/episodes/episode-1'), episodeDoc('admin-1', {
    isPublished: true,
    seriesIsPublished: false,
  })));
});

test('episode cannot claim a published parent when the parent remains draft', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series/series-1'), seriesDoc('owner-1'));
  });
  const db = env.authenticatedContext('admin-1').firestore();
  await assertFails(setDoc(doc(db, 'series/series-1/episodes/episode-1'), episodeDoc('admin-1', {
    seriesIsPublished: true,
  })));
});

test('episode publication and parent publication can be committed atomically', async () => {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), 'series/series-1'), seriesDoc('owner-1'));
  });
  const db = env.authenticatedContext('admin-1').firestore();
  const batch = writeBatch(db);
  batch.set(doc(db, 'series/series-1'), seriesDoc('admin-1', {
    publicationStatus: 'published',
    isPublished: true,
    publicCatalogEligible: true,
    totalEpisodesCount: 1,
    publishedEpisodesCount: 1,
    publishedToAudienceEpisodesCount: 1,
  }));
  batch.set(doc(db, 'series/series-1/episodes/episode-1'), episodeDoc('admin-1', {
    isPublished: true,
    seriesIsPublished: true,
  }));
  await assertSucceeds(batch.commit());
});
