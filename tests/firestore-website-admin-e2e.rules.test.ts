import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { after, before, beforeEach, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  initializeTestEnvironment,
  assertSucceeds,
  RulesTestEnvironment,
} from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, updateDoc, writeBatch } from 'firebase/firestore';

const projectId = 'demo-dramaplus-admin-rules';
const ownerUid = 'primary-owner-test';
const adminUid = 'admin-test';
const seriesId = 'website-admin-e2e';
const episodeId = 'episode-001';
const expiry = Date.now() + 30 * 24 * 60 * 60 * 1000;
let env: RulesTestEnvironment;

before(async () => {
  const rules = readFileSync(resolve(process.cwd(), 'docs/reference/android-schema/firestore_8eb97a23.rules'), 'utf8');
  env = await initializeTestEnvironment({
    projectId,
    firestore: { rules, host: '127.0.0.1', port: 8080 },
  });
});

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    await setDoc(doc(db, 'admins', ownerUid), {
      uid: ownerUid, email: 'owner@example.test', role: 'owner', enabled: true, isPrimaryOwner: true,
    });
    await setDoc(doc(db, 'admins', adminUid), {
      uid: adminUid, email: 'admin@example.test', role: 'admin', enabled: true,
    });
    await setDoc(doc(db, 'app_config', 'owner_guard'), {
      primaryOwnerUid: ownerUid, activeOwnerUids: [ownerUid], updatedAtEpochMs: 1,
    });
  });
});

after(async () => {
  await env.cleanup();
});

describe('Website admin publication contract against the Android Firestore rules snapshot', () => {
  it('creates a draft, writes owner-only rights, adds an approved episode, publishes, and unpublishes without deleting records', async () => {
    const adminDb = env.authenticatedContext(adminUid).firestore();
    const ownerDb = env.authenticatedContext(ownerUid).firestore();

    await assertSucceeds(setDoc(doc(adminDb, 'series', seriesId), {
      seriesId,
      title: 'End-to-end fixture',
      description: 'A test-only record for the website publication contract.',
      category: 'drama',
      isFeatured: false,
      isExclusive: false,
      isPublished: false,
      publicationStatus: 'draft',
      totalEpisodesCount: 0,
      publishedEpisodesCount: 0,
      publishedToAudienceEpisodesCount: 0,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    }));

    const rightsBatch = writeBatch(ownerDb);
    rightsBatch.set(doc(ownerDb, 'series_rights', seriesId), {
      seriesId,
      rightsHolder: 'Fixture Rights Holder',
      licenseType: 'original',
      contractReferenceNumber: 'E2E-001',
      contractSummaryAndTerms: 'Isolated emulator contract for the website admin workflow.',
      authorizedRegions: 'KW',
      licenseValidFromEpochMs: 1,
      licenseExpiresAtEpochMs: expiry,
      verifiedByUid: ownerUid,
      updatedAtEpochMs: Date.now(),
    });
    rightsBatch.update(doc(ownerDb, 'series', seriesId), {
      rightsHolder: 'Fixture Rights Holder',
      licenseType: 'original',
      updatedAtEpochMs: Date.now(),
      updatedByUid: ownerUid,
    });
    await assertSucceeds(rightsBatch.commit());

    const episodeBatch = writeBatch(adminDb);
    episodeBatch.set(doc(adminDb, 'series', seriesId, 'episodes', episodeId), {
      episodeId,
      seriesId,
      episodeNumber: 1,
      title: 'Episode 1',
      synopsis: 'Test episode',
      durationLabel: '1 min',
      durationSeconds: 60,
      videoUrl: 'https://res.cloudinary.com/demo/video/upload/v1/episode.mp4',
      isPublished: true,
      seriesIsPublished: false,
      isLockedByDefault: false,
      unlockCostCoins: 0,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    });
    episodeBatch.update(doc(adminDb, 'series', seriesId), {
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 0,
      lastMutatedEpisodeId: episodeId,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    });
    await assertSucceeds(episodeBatch.commit());

    const publishBatch = writeBatch(ownerDb);
    publishBatch.update(doc(ownerDb, 'series', seriesId, 'episodes', episodeId), {
      seriesIsPublished: true,
      updatedAtEpochMs: Date.now(),
      updatedByUid: ownerUid,
    });
    publishBatch.update(doc(ownerDb, 'series', seriesId), {
      isPublished: true,
      publicationStatus: 'published',
      publicCatalogEligible: true,
      rightsExpireAtEpochMs: expiry,
      publishedToAudienceEpisodesCount: 1,
      lastMutatedEpisodeId: episodeId,
      updatedAtEpochMs: Date.now(),
      updatedByUid: ownerUid,
    });
    await assertSucceeds(publishBatch.commit());

    const unpublishBatch = writeBatch(adminDb);
    unpublishBatch.update(doc(adminDb, 'series', seriesId, 'episodes', episodeId), {
      seriesIsPublished: false,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    });
    unpublishBatch.update(doc(adminDb, 'series', seriesId), {
      isPublished: false,
      publicationStatus: 'unpublishing',
      publicCatalogEligible: false,
      rightsExpireAtEpochMs: 0,
      publishedToAudienceEpisodesCount: 0,
      lastMutatedEpisodeId: episodeId,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    });
    await assertSucceeds(unpublishBatch.commit());

    await assertSucceeds(updateDoc(doc(adminDb, 'series', seriesId), {
      publicationStatus: 'draft',
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    }));

    const retainedSeries = await getDoc(doc(adminDb, 'series', seriesId));
    const retainedEpisode = await getDoc(doc(adminDb, 'series', seriesId, 'episodes', episodeId));
    assert.equal(retainedSeries.exists(), true);
    assert.equal(retainedEpisode.exists(), true);
    assert.equal(retainedSeries.data()?.publicationStatus, 'draft');
    assert.equal(retainedSeries.data()?.totalEpisodesCount, 1);
  });
});
