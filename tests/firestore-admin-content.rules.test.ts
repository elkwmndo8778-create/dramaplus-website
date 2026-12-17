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
import { doc, getDoc, setDoc } from 'firebase/firestore';

const projectId = 'demo-dramaplus-admin-rules';
const ownerUid = 'primary-owner-test';
const adminUid = 'admin-test';
const userUid = 'regular-user-test';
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
      uid: ownerUid, email: 'owner@example.test', role: 'owner',
      enabled: true, isPrimaryOwner: true,
    });
    await setDoc(doc(db, 'admins', adminUid), {
      uid: adminUid, email: 'admin@example.test', role: 'admin', enabled: true,
    });
    await setDoc(doc(db, 'app_config', 'owner_guard'), {
      primaryOwnerUid: ownerUid, activeOwnerUids: [ownerUid], updatedAtEpochMs: 1,
    });
    await setDoc(doc(db, 'series_rights', 'rights-fixture'), {
      seriesId: 'rights-fixture',
      rightsHolder: 'Fixture Rights Holder',
      licenseType: 'original',
      contractReferenceNumber: 'TEST-001',
      contractSummaryAndTerms: 'Isolated emulator fixture contract.',
      authorizedRegions: 'KW',
      licenseValidFromEpochMs: 1,
      verifiedByUid: ownerUid,
      updatedAtEpochMs: 1,
    });
  });
});

after(async () => {
  await env.cleanup();
});

describe('Drama Plus admin content Firestore rules (reference rules only)', () => {
  it('denies unauthenticated and regular users access to private series rights', async () => {
    const path = doc(env.unauthenticatedContext().firestore(), 'series_rights', 'rights-fixture');
    await assertFails(getDoc(path));
    const userPath = doc(env.authenticatedContext(userUid).firestore(), 'series_rights', 'rights-fixture');
    await assertFails(getDoc(userPath));
  });

  it('denies a secondary admin access to private series rights', async () => {
    const db = env.authenticatedContext(adminUid).firestore();
    await assertFails(getDoc(doc(db, 'series_rights', 'rights-fixture')));
  });

  it('allows only the primary owner to read private series rights', async () => {
    const db = env.authenticatedContext(ownerUid).firestore();
    await assertSucceeds(getDoc(doc(db, 'series_rights', 'rights-fixture')));
  });

  it('denies regular users from creating a series draft', async () => {
    const db = env.authenticatedContext(userUid).firestore();
    await assertFails(setDoc(doc(db, 'series', 'user-created'), {
      seriesId: 'user-created', title: 'Blocked', description: 'Should be denied',
      category: 'drama', isFeatured: false, isExclusive: false,
      isPublished: false, publicationStatus: 'draft', publicCatalogEligible: false,
      rightsExpireAtEpochMs: 0, totalEpisodesCount: 0, publishedEpisodesCount: 0,
      publishedToAudienceEpisodesCount: 0, updatedAtEpochMs: 1,
    }));
  });

  it('allows an enabled admin to create a schema-valid unpublished draft', async () => {
    const db = env.authenticatedContext(adminUid).firestore();
    await assertSucceeds(setDoc(doc(db, 'series', 'admin-draft'), {
      seriesId: 'admin-draft', title: 'Admin Draft', description: 'Isolated test draft',
      category: 'drama', isFeatured: false, isExclusive: false,
      isPublished: false, publicationStatus: 'draft', publicCatalogEligible: false,
      rightsExpireAtEpochMs: 0, totalEpisodesCount: 0, publishedEpisodesCount: 0,
      publishedToAudienceEpisodesCount: 0, updatedAtEpochMs: 1,
    }));
  });

  it('denies a secondary admin from creating or changing series rights', async () => {
    const db = env.authenticatedContext(adminUid).firestore();
    await assertFails(setDoc(doc(db, 'series_rights', 'admin-rights'), {
      seriesId: 'admin-rights', rightsHolder: 'Holder',
      licenseType: 'original', contractReferenceNumber: 'TEST-002',
      contractSummaryAndTerms: 'A sufficiently long test contract summary.',
      authorizedRegions: 'KW', licenseValidFromEpochMs: 1,
      verifiedByUid: adminUid, updatedAtEpochMs: 1,
    }));
  });
});
