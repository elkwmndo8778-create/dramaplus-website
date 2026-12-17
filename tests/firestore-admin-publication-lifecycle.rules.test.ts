import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { after, before, beforeEach, describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
  RulesTestEnvironment,
} from '@firebase/rules-unit-testing';
import { doc, setDoc, writeBatch, getDoc, updateDoc } from 'firebase/firestore';

const projectId = 'demo-dramaplus-admin-rules';
const ownerUid = 'primary-owner-test';
const adminUid = 'admin-test';
const seriesId = 'lifecycle-fixture';
const expiry = Date.now() + 30 * 24 * 60 * 60 * 1000;
let env: RulesTestEnvironment;

const seriesFixture = (status: 'draft' | 'publishing' | 'published' | 'unpublishing', total: number, approved: number, audience: number) => ({
  seriesId,
  title: 'Lifecycle Fixture',
  description: 'A test-only series for publication state transitions.',
  category: 'drama',
  isFeatured: false,
  isExclusive: false,
  rightsHolder: 'Fixture Rights Holder',
  licenseType: 'original',
  isPublished: status === 'published',
  publicationStatus: status,
  publicCatalogEligible: status === 'published',
  rightsExpireAtEpochMs: status === 'published' ? expiry : 0,
  totalEpisodesCount: total,
  publishedEpisodesCount: approved,
  publishedToAudienceEpisodesCount: audience,
  updatedAtEpochMs: 1,
});

const episodeFixture = (id: string, number: number, audience: boolean) => ({
  episodeId: id,
  seriesId,
  episodeNumber: number,
  title: `Episode ${number}`,
  synopsis: 'Isolated publication lifecycle fixture.',
  durationLabel: '1 min',
  durationSeconds: 60,
  videoUrl: 'https://res.cloudinary.com/demo/video/upload/v1/episode.mp4',
  isPublished: true,
  seriesIsPublished: audience,
  isLockedByDefault: false,
  unlockCostCoins: 0,
  updatedAtEpochMs: 1,
});

async function seedLifecycle(
  status: 'draft' | 'publishing' | 'published' | 'unpublishing',
  episodes: Array<{ id: string; number: number; audience: boolean }>,
  includeRights = true,
) {
  await env.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    const audience = episodes.filter(item => item.audience).length;
    await setDoc(doc(db, 'series', seriesId), seriesFixture(status, episodes.length, episodes.length, audience));
    for (const item of episodes) {
      await setDoc(doc(db, 'series', seriesId, 'episodes', item.id), episodeFixture(item.id, item.number, item.audience));
    }
    if (includeRights) {
      await setDoc(doc(db, 'series_rights', seriesId), {
        seriesId,
        rightsHolder: 'Fixture Rights Holder',
        licenseType: 'original',
        contractReferenceNumber: 'LIFECYCLE-001',
        contractSummaryAndTerms: 'Isolated test contract for publication lifecycle.',
        authorizedRegions: 'KW',
        licenseValidFromEpochMs: 1,
        licenseExpiresAtEpochMs: expiry,
        verifiedByUid: ownerUid,
        updatedAtEpochMs: 1,
      });
    }
  });
}

async function audienceStep(uid: string, episodeId: string, publish: boolean, status: string, audienceCount: number) {
  const db = env.authenticatedContext(uid).firestore();
  const batch = writeBatch(db);
  batch.update(doc(db, 'series', seriesId, 'episodes', episodeId), {
    seriesIsPublished: publish,
    updatedAtEpochMs: Date.now(),
    updatedByUid: uid,
  });
  batch.update(doc(db, 'series', seriesId), {
    isPublished: status === 'published',
    publicationStatus: status,
    publicCatalogEligible: status === 'published',
    rightsExpireAtEpochMs: status === 'published' ? expiry : 0,
    publishedToAudienceEpisodesCount: audienceCount,
    lastMutatedEpisodeId: episodeId,
    updatedAtEpochMs: Date.now(),
    updatedByUid: uid,
  });
  await batch.commit();
}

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

describe('Drama Plus publication lifecycle Firestore rules (reference rules only)', () => {
  it('publishes multiple approved episodes one atomic audience step at a time', async () => {
    await seedLifecycle('draft', [
      { id: 'episode-1', number: 1, audience: false },
      { id: 'episode-2', number: 2, audience: false },
    ]);

    await assertSucceeds(audienceStep(ownerUid, 'episode-1', true, 'publishing', 1));
    let db = env.authenticatedContext(ownerUid).firestore();
    let series = await getDoc(doc(db, 'series', seriesId));
    assert.equal(series.data()?.publicationStatus, 'publishing');
    assert.equal(series.data()?.publishedToAudienceEpisodesCount, 1);

    await assertSucceeds(audienceStep(ownerUid, 'episode-2', true, 'published', 2));
    series = await getDoc(doc(db, 'series', seriesId));
    assert.equal(series.data()?.publicationStatus, 'published');
    assert.equal(series.data()?.isPublished, true);
    assert.equal(series.data()?.publicCatalogEligible, true);
    assert.equal(series.data()?.publishedToAudienceEpisodesCount, 2);
  });

  it('rejects the final published seal when the caller is a secondary admin', async () => {
    await seedLifecycle('publishing', [{ id: 'episode-1', number: 1, audience: false }]);
    await assertFails(audienceStep(adminUid, 'episode-1', true, 'published', 1));
  });

  it('rejects final publication when the matching rights document is missing', async () => {
    await seedLifecycle('draft', [{ id: 'episode-1', number: 1, audience: false }], false);
    await assertFails(audienceStep(ownerUid, 'episode-1', true, 'published', 1));
  });

  it('allows descriptive metadata edits on a published series while locking publication seals and counters', async () => {
    await seedLifecycle('published', [{ id: 'episode-1', number: 1, audience: true }]);
    const db = env.authenticatedContext(ownerUid).firestore();
    const seriesRef = doc(db, 'series', seriesId);

    await assertSucceeds(updateDoc(seriesRef, {
      title: 'Updated Published Title',
      description: 'Updated descriptive metadata for the published catalog.',
      updatedAtEpochMs: Date.now(),
      updatedByUid: ownerUid,
    }));

    await assertFails(updateDoc(seriesRef, {
      isPublished: false,
      updatedAtEpochMs: Date.now(),
      updatedByUid: ownerUid,
    }));

    await assertFails(updateDoc(seriesRef, {
      publishedEpisodesCount: 0,
      updatedAtEpochMs: Date.now(),
      updatedByUid: ownerUid,
    }));
  });

  it('prevents publishing a series with zero approved episodes', async () => {
    await seedLifecycle('draft', []);
    const db = env.authenticatedContext(ownerUid).firestore();
    await assertFails(updateDoc(doc(db, 'series', seriesId), {
      isPublished: true,
      publicationStatus: 'published',
      publicCatalogEligible: true,
      rightsExpireAtEpochMs: expiry,
      updatedAtEpochMs: Date.now(),
      updatedByUid: ownerUid,
    }));
  });

  it('unpublishes multiple audience episodes in reverse order and keeps counters synchronized', async () => {
    await seedLifecycle('published', [
      { id: 'episode-1', number: 1, audience: true },
      { id: 'episode-2', number: 2, audience: true },
    ]);

    await assertSucceeds(audienceStep(adminUid, 'episode-2', false, 'unpublishing', 1));
    let db = env.authenticatedContext(adminUid).firestore();
    let series = await getDoc(doc(db, 'series', seriesId));
    assert.equal(series.data()?.publicationStatus, 'unpublishing');
    assert.equal(series.data()?.publishedToAudienceEpisodesCount, 1);

    await assertSucceeds(audienceStep(adminUid, 'episode-1', false, 'draft', 0));
    series = await getDoc(doc(db, 'series', seriesId));
    assert.equal(series.data()?.publicationStatus, 'draft');
    assert.equal(series.data()?.isPublished, false);
    assert.equal(series.data()?.publicCatalogEligible, false);
    assert.equal(series.data()?.publishedToAudienceEpisodesCount, 0);
  });

  it('resumes an interrupted publishing transition from the persisted audience counter', async () => {
    await seedLifecycle('publishing', [
      { id: 'episode-1', number: 1, audience: true },
      { id: 'episode-2', number: 2, audience: false },
    ]);
    await assertSucceeds(audienceStep(ownerUid, 'episode-2', true, 'published', 2));
    const db = env.authenticatedContext(ownerUid).firestore();
    const series = await getDoc(doc(db, 'series', seriesId));
    assert.equal(series.data()?.publicationStatus, 'published');
    assert.equal(series.data()?.publishedToAudienceEpisodesCount, 2);
  });

  it('finalizes an interrupted unpublishing transition once no audience episodes remain', async () => {
    await seedLifecycle('unpublishing', [{ id: 'episode-1', number: 1, audience: false }]);
    const db = env.authenticatedContext(adminUid).firestore();
    const batch = writeBatch(db);
    batch.update(doc(db, 'series', seriesId), {
      isPublished: false,
      publicationStatus: 'draft',
      publicCatalogEligible: false,
      rightsExpireAtEpochMs: 0,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    });
    await assertSucceeds(batch.commit());
  });
});
