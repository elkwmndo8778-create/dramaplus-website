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
import { doc, setDoc, updateDoc, writeBatch } from 'firebase/firestore';

const projectId = 'demo-dramaplus-admin-rules';
const ownerUid = 'primary-owner-test';
const adminUid = 'admin-test';
const seriesId = 'website-admin-e2e-diagnostics';
const episodeId = 'episode-diagnostic';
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

const episodePayload = () => ({
  episodeId,
  seriesId,
  episodeNumber: 1,
  title: 'Diagnostic episode',
  synopsis: 'Isolated create check',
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

async function createDraftSeries() {
  const adminDb = env.authenticatedContext(adminUid).firestore();
  await assertSucceeds(setDoc(doc(adminDb, 'series', seriesId), {
    seriesId,
    title: 'Diagnostic fixture',
    description: 'Isolated emulator-only diagnostic fixture.',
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
  return adminDb;
}

describe('Website admin episode/counter diagnostics (Android rules reference only)', () => {
  it('allows the complete episode-create and parent-counter batch used by the website service', async () => {
    const db = await createDraftSeries();
    const batch = writeBatch(db);
    batch.set(doc(db, 'series', seriesId, 'episodes', episodeId), episodePayload());
    batch.update(doc(db, 'series', seriesId), {
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 0,
      lastMutatedEpisodeId: episodeId,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    });
    await assertSucceeds(batch.commit());
  });

  it('rejects an episode create without the matching parent counter update', async () => {
    const db = await createDraftSeries();
    await assertFails(setDoc(doc(db, 'series', seriesId, 'episodes', episodeId), episodePayload()));
  });

  it('rejects a parent counter increment without the matching episode after-state', async () => {
    const db = await createDraftSeries();
    await assertFails(updateDoc(doc(db, 'series', seriesId), {
      totalEpisodesCount: 1,
      publishedEpisodesCount: 1,
      publishedToAudienceEpisodesCount: 0,
      lastMutatedEpisodeId: episodeId,
      updatedAtEpochMs: Date.now(),
      updatedByUid: adminUid,
    }));
  });
});
