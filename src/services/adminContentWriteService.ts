import {
  Firestore,
  doc,
  getDocFromServer,
  setDoc,
  updateDoc,
  writeBatch,
  collection,
  getDocsFromServer,
  deleteField,
} from 'firebase/firestore';
import { VerifiedAdminProfile } from '../types/adminAuth';
import { getFirebaseClient } from '../lib/firebaseClient';

export type AdminSeriesDraftInput = {
  seriesId: string;
  title: string;
  description: string;
  category: 'drama' | 'action' | 'romance' | 'comedy' | 'thriller';
  isFeatured: boolean;
  isExclusive: boolean;
  tagline?: string;
  secondaryCategory?: 'drama' | 'action' | 'romance' | 'comedy' | 'thriller';
  coverKey?: string;
  coverImageUrl?: string;
  rating?: number;
  releaseYear?: number;
  cast?: string[];
  director?: string;
  ageRating?: string;
};

export type AdminEpisodeInput = {
  episodeId: string;
  episodeNumber: number;
  title: string;
  synopsis: string;
  durationLabel: string;
  durationSeconds: number;
  videoUrl: string;
  isPublished: boolean;
  isLockedByDefault: boolean;
  unlockCostCoins: number;
};

export type AdminSeriesRightsInput = {
  rightsHolder: string;
  licenseType: 'original' | 'exclusive_license' | 'non_exclusive_license' | 'creative_commons' | 'public_domain';
  contractReferenceNumber: string;
  contractSummaryAndTerms: string;
  authorizedRegions: string;
  licenseValidFromEpochMs: number;
  licenseExpiresAtEpochMs?: number | null;
  contractDocumentSha256?: string;
  licensorContactEmail?: string;
  internalNotes?: string;
};

function requireAdmin(profile: VerifiedAdminProfile | null | undefined): VerifiedAdminProfile {
  if (!profile?.uid?.trim() || !['admin', 'owner'].includes(profile.role) ||
      !['admin', 'secondary_owner', 'primary_owner'].includes(profile.accessLevel)) {
    throw new Error('ADMIN_SESSION_REQUIRED');
  }
  return profile;
}

function requirePrimaryOwner(profile: VerifiedAdminProfile | null | undefined): VerifiedAdminProfile {
  const verified = requireAdmin(profile);
  if (!verified.isPrimaryOwner || verified.accessLevel !== 'primary_owner') {
    throw new Error('PRIMARY_OWNER_REQUIRED');
  }
  return verified;
}

function requireDb(): Firestore {
  const client = getFirebaseClient();
  if (!client.configured || !client.db) throw new Error('FIREBASE_NOT_CONFIGURED');
  return client.db;
}

function cleanString(value: string, field: string, min: number, max: number): string {
  const clean = value.trim();
  if (clean.length < min || clean.length > max) throw new Error(`INVALID_${field.toUpperCase()}`);
  return clean;
}

function validateSeriesInput(input: AdminSeriesDraftInput): AdminSeriesDraftInput {
  const seriesId = cleanString(input.seriesId, 'series_id', 1, 120);
  if (!/^[a-zA-Z0-9_-]+$/.test(seriesId)) throw new Error('INVALID_SERIES_ID');
  cleanString(input.title, 'title', 1, 120);
  cleanString(input.description, 'description', 1, 2500);
  if (!['drama', 'action', 'romance', 'comedy', 'thriller'].includes(input.category)) throw new Error('INVALID_CATEGORY');
  if (input.tagline !== undefined && input.tagline.length > 200) throw new Error('INVALID_TAGLINE');
  if (input.coverKey !== undefined && input.coverKey.length > 120) throw new Error('INVALID_COVER_KEY');
  if (input.coverImageUrl && !/^https:\/\//i.test(input.coverImageUrl)) throw new Error('INVALID_COVER_URL');
  if (input.rating !== undefined && (!Number.isFinite(input.rating) || input.rating < 0 || input.rating > 5)) throw new Error('INVALID_RATING');
  if (input.releaseYear !== undefined && (!Number.isInteger(input.releaseYear) || input.releaseYear < 1950 || input.releaseYear > 2100)) throw new Error('INVALID_RELEASE_YEAR');
  if (input.cast && (input.cast.length > 10 || input.cast.some(x => typeof x !== 'string' || x.trim().length < 1 || x.length > 80))) throw new Error('INVALID_CAST');
  return { ...input, seriesId };
}

function validateEpisodeInput(input: AdminEpisodeInput): AdminEpisodeInput {
  const episodeId = cleanString(input.episodeId, 'episode_id', 1, 120);
  if (!/^[a-zA-Z0-9_-]+$/.test(episodeId)) throw new Error('INVALID_EPISODE_ID');
  cleanString(input.title, 'episode_title', 1, 150);
  cleanString(input.synopsis, 'episode_synopsis', 0, 2500);
  cleanString(input.durationLabel, 'duration_label', 1, 20);
  if (!Number.isInteger(input.episodeNumber) || input.episodeNumber < 1 || input.episodeNumber > 5000) throw new Error('INVALID_EPISODE_NUMBER');
  if (!Number.isInteger(input.durationSeconds) || input.durationSeconds < 1 || input.durationSeconds > 14400) throw new Error('INVALID_DURATION');
  if (!Number.isInteger(input.unlockCostCoins) || input.unlockCostCoins < 0 || input.unlockCostCoins > 10000) throw new Error('INVALID_UNLOCK_COST');
  if (input.isLockedByDefault ? input.unlockCostCoins < 1 : input.unlockCostCoins !== 0) throw new Error('INVALID_LOCK_CONFIGURATION');
  if (input.isPublished && !isTrustedVideoUrl(input.videoUrl)) throw new Error('INVALID_TRUSTED_VIDEO_URL');
  if (!input.isPublished && input.videoUrl !== '' && !isTrustedVideoUrl(input.videoUrl)) throw new Error('INVALID_TRUSTED_VIDEO_URL');
  return input;
}

function isTrustedVideoUrl(value: string): boolean {
  if (value.length < 24 || value.length > 2048 || /\.\.|\\|@/.test(value)) return false;
  return /^https:\/\/(?:[a-zA-Z0-9-]+\.)?res\.cloudinary\.com\/[a-zA-Z0-9_-]+\/video\/upload\/[^?#\s]+\.(?:mp4|m3u8|mpd|webm)(?:\?[a-zA-Z0-9_=&%-]*)?$/i.test(value)
    || /^https:\/\/(?:firebasestorage\.googleapis\.com\/v0\/b\/|storage\.googleapis\.com\/)[^?#\s]+\.(?:mp4|m3u8|mpd|webm)(?:\?[a-zA-Z0-9_=&%.-]*)?$/i.test(value);
}

function assertSeriesMetadataEditable(data: Record<string, unknown>): void {
  // Firestore Rules permit descriptive metadata edits in draft/published only.
  // Publication transitions and counter changes remain exclusively in lifecycle operations.
  if (!['draft', 'published'].includes(String(data.publicationStatus))) {
    throw new Error('SERIES_METADATA_NOT_EDITABLE_DURING_TRANSITION');
  }
  if (data.publicationStatus === 'published' &&
      (data.isPublished !== true || data.publicCatalogEligible !== true)) {
    throw new Error('PUBLISHED_SERIES_STATE_INCONSISTENT');
  }
  if (data.publicationStatus === 'draft' &&
      (data.isPublished !== false || data.publicCatalogEligible === true)) {
    throw new Error('DRAFT_SERIES_STATE_INCONSISTENT');
  }
}

function assertDraftSeries(data: Record<string, unknown>): void {
  if (data.publicationStatus !== 'draft' || data.isPublished !== false ||
      data.publicCatalogEligible === true) {
    throw new Error('SERIES_NOT_EDITABLE_IN_DRAFT');
  }
}

export async function createAdminSeriesDraft(
  profile: VerifiedAdminProfile,
  input: AdminSeriesDraftInput
): Promise<void> {
  const actor = requireAdmin(profile);
  const db = requireDb();
  const valid = validateSeriesInput(input);
  const ref = doc(db, 'series', valid.seriesId);
  const existing = await getDocFromServer(ref);
  if (existing.exists()) throw new Error('SERIES_ALREADY_EXISTS');
  const now = Date.now();
  const payload: Record<string, unknown> = {
    seriesId: valid.seriesId,
    title: valid.title.trim(),
    description: valid.description.trim(),
    category: valid.category,
    isFeatured: valid.isFeatured,
    isExclusive: valid.isExclusive,
    isPublished: false,
    publicationStatus: 'draft',
    totalEpisodesCount: 0,
    publishedEpisodesCount: 0,
    publishedToAudienceEpisodesCount: 0,
    updatedAtEpochMs: now,
    updatedByUid: actor.uid,
  };
  for (const key of ['tagline', 'secondaryCategory', 'coverKey', 'coverImageUrl', 'rating', 'releaseYear', 'cast', 'director', 'ageRating'] as const) {
    const value = valid[key];
    if (value !== undefined) payload[key] = value;
  }
  await setDoc(ref, payload);
}

export async function updateAdminSeriesDraft(
  profile: VerifiedAdminProfile,
  seriesId: string,
  input: Omit<AdminSeriesDraftInput, 'seriesId'>
): Promise<void> {
  const actor = requireAdmin(profile);
  const db = requireDb();
  const valid = validateSeriesInput({ ...input, seriesId });
  const ref = doc(db, 'series', valid.seriesId);
  const snapshot = await getDocFromServer(ref);
  if (!snapshot.exists()) throw new Error('SERIES_NOT_FOUND');
  const current = snapshot.data() as Record<string, unknown>;
  assertSeriesMetadataEditable(current);
  const payload: Record<string, unknown> = {
    title: valid.title.trim(),
    description: valid.description.trim(),
    category: valid.category,
    isFeatured: valid.isFeatured,
    isExclusive: valid.isExclusive,
    updatedAtEpochMs: Date.now(),
    updatedByUid: actor.uid,
  };
  for (const key of ['tagline', 'secondaryCategory', 'coverKey', 'coverImageUrl', 'rating', 'releaseYear', 'cast', 'director', 'ageRating'] as const) {
    const value = valid[key];
    if (value !== undefined) payload[key] = value;
  }
  await updateDoc(ref, payload);
}

export async function saveAdminEpisode(
  profile: VerifiedAdminProfile,
  seriesId: string,
  input: AdminEpisodeInput,
  mode: 'create' | 'update'
): Promise<void> {
  const actor = requireAdmin(profile);
  const db = requireDb();
  if (!/^[a-zA-Z0-9_-]{1,120}$/.test(seriesId)) throw new Error('INVALID_SERIES_ID');
  const valid = validateEpisodeInput(input);
  const seriesRef = doc(db, 'series', seriesId);
  const episodeRef = doc(db, 'series', seriesId, 'episodes', valid.episodeId);
  const [seriesSnapshot, episodeSnapshot] = await Promise.all([
    getDocFromServer(seriesRef),
    getDocFromServer(episodeRef),
  ]);
  if (!seriesSnapshot.exists()) throw new Error('SERIES_NOT_FOUND');
  const series = seriesSnapshot.data() as Record<string, unknown>;
  assertDraftSeries(series);
  if (mode === 'create' && episodeSnapshot.exists()) throw new Error('EPISODE_ALREADY_EXISTS');
  if (mode === 'update' && !episodeSnapshot.exists()) throw new Error('EPISODE_NOT_FOUND');

  const oldEpisode = episodeSnapshot.exists() ? episodeSnapshot.data() as Record<string, unknown> : {};
  const oldPublished = oldEpisode.isPublished === true;
  const publishedDelta = mode === 'create' ? (valid.isPublished ? 1 : 0) : (Number(valid.isPublished) - Number(oldPublished));
  const now = Date.now();
  const batch = writeBatch(db);
  const episodePayload = {
    episodeId: valid.episodeId,
    seriesId,
    episodeNumber: valid.episodeNumber,
    title: valid.title.trim(),
    synopsis: valid.synopsis.trim(),
    durationLabel: valid.durationLabel.trim(),
    durationSeconds: valid.durationSeconds,
    videoUrl: valid.videoUrl,
    isPublished: valid.isPublished,
    seriesIsPublished: false,
    isLockedByDefault: valid.isLockedByDefault,
    unlockCostCoins: valid.unlockCostCoins,
    updatedAtEpochMs: now,
    updatedByUid: actor.uid,
  };
  if (mode === 'create') batch.set(episodeRef, episodePayload);
  else batch.update(episodeRef, episodePayload);
  batch.update(seriesRef, {
    totalEpisodesCount: Number(series.totalEpisodesCount ?? 0) + (mode === 'create' ? 1 : 0),
    publishedEpisodesCount: Number(series.publishedEpisodesCount ?? 0) + publishedDelta,
    publishedToAudienceEpisodesCount: Number(series.publishedToAudienceEpisodesCount ?? 0),
    lastMutatedEpisodeId: valid.episodeId,
    updatedAtEpochMs: now,
    updatedByUid: actor.uid,
  });
  await batch.commit();
}

export async function saveAdminSeriesRights(
  profile: VerifiedAdminProfile,
  seriesId: string,
  input: AdminSeriesRightsInput
): Promise<void> {
  const actor = requirePrimaryOwner(profile);
  const db = requireDb();
  if (!/^[a-zA-Z0-9_-]{1,120}$/.test(seriesId)) throw new Error('INVALID_SERIES_ID');
  if (!['original', 'exclusive_license', 'non_exclusive_license', 'creative_commons', 'public_domain'].includes(input.licenseType)) throw new Error('INVALID_LICENSE_TYPE');
  const rightsHolder = cleanString(input.rightsHolder, 'rights_holder', 1, 160);
  const contractReferenceNumber = cleanString(input.contractReferenceNumber, 'contract_reference_number', 1, 120);
  const contractSummaryAndTerms = cleanString(input.contractSummaryAndTerms, 'contract_summary', 10, 5000);
  const authorizedRegions = cleanString(input.authorizedRegions, 'authorized_regions', 1, 120);
  if (!Number.isInteger(input.licenseValidFromEpochMs) || input.licenseValidFromEpochMs < 0) throw new Error('INVALID_LICENSE_START');
  if (input.licenseExpiresAtEpochMs != null && (!Number.isInteger(input.licenseExpiresAtEpochMs) || input.licenseExpiresAtEpochMs <= input.licenseValidFromEpochMs)) throw new Error('INVALID_LICENSE_EXPIRY');
  if (input.contractDocumentSha256 && !/^[a-fA-F0-9]{64}$/.test(input.contractDocumentSha256)) throw new Error('INVALID_CONTRACT_SHA256');
  if (input.licensorContactEmail && (input.licensorContactEmail.length < 3 || input.licensorContactEmail.length > 254)) throw new Error('INVALID_LICENSOR_EMAIL');
  if (input.internalNotes && input.internalNotes.length > 1000) throw new Error('INVALID_INTERNAL_NOTES');
  const seriesRef = doc(db, 'series', seriesId);
  const seriesSnapshot = await getDocFromServer(seriesRef);
  if (!seriesSnapshot.exists()) throw new Error('SERIES_NOT_FOUND');
  assertDraftSeries(seriesSnapshot.data() as Record<string, unknown>);
  const rightsRef = doc(db, 'series_rights', seriesId);
  const existingRightsSnap = await getDocFromServer(rightsRef);
  const existingRights = existingRightsSnap.exists()
    ? existingRightsSnap.data() as Record<string, unknown>
    : {};
  const now = Date.now();
  const payload: Record<string, unknown> = {
    seriesId,
    rightsHolder,
    licenseType: input.licenseType,
    contractReferenceNumber,
    contractSummaryAndTerms,
    authorizedRegions,
    licenseValidFromEpochMs: input.licenseValidFromEpochMs,
    verifiedByUid: actor.uid,
    updatedAtEpochMs: now,
  };
  if (input.licenseExpiresAtEpochMs === null) payload.licenseExpiresAtEpochMs = deleteField();
  else if (input.licenseExpiresAtEpochMs !== undefined) payload.licenseExpiresAtEpochMs = input.licenseExpiresAtEpochMs;
  else if (existingRights.licenseExpiresAtEpochMs !== undefined) payload.licenseExpiresAtEpochMs = existingRights.licenseExpiresAtEpochMs;
  for (const key of ['contractDocumentSha256', 'licensorContactEmail', 'internalNotes'] as const) {
    const supplied = input[key];
    if (supplied !== undefined) payload[key] = supplied;
    else if (existingRights[key] !== undefined) payload[key] = existingRights[key];
  }
  const batch = writeBatch(db);
  batch.set(rightsRef, payload, { merge: true });
  batch.update(seriesRef, {
    rightsHolder,
    licenseType: input.licenseType,
    updatedAtEpochMs: now,
    updatedByUid: actor.uid,
  });
  await batch.commit();
}

/**
 * Executes the Firestore Rules publication state machine one episode at a time.
 * Final publication is restricted to the verified Primary Owner by Firestore Rules.
 */
export async function publishAdminSeries(
  profile: VerifiedAdminProfile,
  seriesId: string
): Promise<void> {
  const actor = requirePrimaryOwner(profile);
  const db = requireDb();
  if (!/^[a-zA-Z0-9_-]{1,120}$/.test(seriesId)) throw new Error('INVALID_SERIES_ID');
  const seriesRef = doc(db, 'series', seriesId);
  const [seriesSnap, rightsSnap, episodesSnap] = await Promise.all([
    getDocFromServer(seriesRef),
    getDocFromServer(doc(db, 'series_rights', seriesId)),
    getDocsFromServer(collection(db, 'series', seriesId, 'episodes')),
  ]);
  if (!seriesSnap.exists()) throw new Error('SERIES_NOT_FOUND');
  if (!rightsSnap.exists()) throw new Error('SERIES_RIGHTS_REQUIRED');
  const series = seriesSnap.data() as Record<string, unknown>;
  if (!['draft', 'publishing'].includes(String(series.publicationStatus))) throw new Error('SERIES_NOT_IN_DRAFT');
  const rights = rightsSnap.data() as Record<string, unknown>;
  if (typeof rights.rightsHolder !== 'string' || typeof rights.licenseType !== 'string' ||
      series.rightsHolder !== rights.rightsHolder || series.licenseType !== rights.licenseType) {
    throw new Error('SERIES_RIGHTS_PARENT_MISMATCH');
  }
  const validFrom = Number(rights.licenseValidFromEpochMs);
  const expiresAt = rights.licenseExpiresAtEpochMs == null ? 9_999_999_999_999 : Number(rights.licenseExpiresAtEpochMs);
  const now = Date.now();
  if (!Number.isInteger(validFrom) || validFrom > now || !Number.isInteger(expiresAt) || expiresAt <= now) {
    throw new Error('SERIES_RIGHTS_NOT_CURRENTLY_VALID');
  }
  const approved = episodesSnap.docs
    .filter(item => item.data().isPublished === true)
    .sort((a, b) => Number(a.data().episodeNumber) - Number(b.data().episodeNumber));
  if (approved.length < 1) throw new Error('NO_APPROVED_EPISODES');
  if (approved.length !== Number(series.publishedEpisodesCount ?? 0)) throw new Error('PUBLISHED_EPISODE_COUNTER_MISMATCH');
  let audienceCount = Number(series.publishedToAudienceEpisodesCount ?? 0);
  const alreadyPublished = approved.filter(item => item.data().seriesIsPublished === true);
  if (alreadyPublished.length !== audienceCount) throw new Error('AUDIENCE_EPISODE_COUNTER_MISMATCH');
  const pending = approved.filter(item => item.data().seriesIsPublished !== true);
  if (pending.length === 0) throw new Error('NO_PENDING_PUBLICATION_STEPS');
  for (let index = 0; index < pending.length; index += 1) {
    const item = pending[index];
    const finalStep = index === pending.length - 1;
    const batch = writeBatch(db);
    batch.update(item.ref, { seriesIsPublished: true, updatedAtEpochMs: Date.now(), updatedByUid: actor.uid });
    audienceCount += 1;
    batch.update(seriesRef, {
      isPublished: finalStep,
      publicationStatus: finalStep ? 'published' : 'publishing',
      publicCatalogEligible: finalStep,
      rightsExpireAtEpochMs: finalStep ? expiresAt : 0,
      publishedToAudienceEpisodesCount: audienceCount,
      lastMutatedEpisodeId: item.id,
      updatedAtEpochMs: Date.now(),
      updatedByUid: actor.uid,
    });
    await batch.commit();
  }
}

/** Reverses audience visibility atomically, preserving every series and episode document. */
export async function unpublishAdminSeries(
  profile: VerifiedAdminProfile,
  seriesId: string
): Promise<void> {
  const actor = requireAdmin(profile);
  const db = requireDb();
  if (!/^[a-zA-Z0-9_-]{1,120}$/.test(seriesId)) throw new Error('INVALID_SERIES_ID');
  const seriesRef = doc(db, 'series', seriesId);
  const [seriesSnap, episodesSnap] = await Promise.all([
    getDocFromServer(seriesRef),
    getDocsFromServer(collection(db, 'series', seriesId, 'episodes')),
  ]);
  if (!seriesSnap.exists()) throw new Error('SERIES_NOT_FOUND');
  const series = seriesSnap.data() as Record<string, unknown>;
  if (!['published', 'publishing', 'unpublishing'].includes(String(series.publicationStatus))) {
    throw new Error('SERIES_NOT_PUBLISHED');
  }
  const audienceEpisodes = episodesSnap.docs
    .filter(item => item.data().isPublished === true && item.data().seriesIsPublished === true)
    .sort((a, b) => Number(b.data().episodeNumber) - Number(a.data().episodeNumber));
  let audienceCount = Number(series.publishedToAudienceEpisodesCount ?? 0);
  if (audienceCount !== audienceEpisodes.length) throw new Error('AUDIENCE_EPISODE_COUNTER_MISMATCH');
  if (audienceCount < 0) throw new Error('INVALID_AUDIENCE_COUNTER');
  if (audienceEpisodes.length === 0) {
    if (series.publicationStatus !== 'unpublishing' || audienceCount !== 0) throw new Error('NO_AUDIENCE_EPISODES');
    await updateDoc(seriesRef, { isPublished: false, publicationStatus: 'draft', publicCatalogEligible: false, rightsExpireAtEpochMs: 0, updatedAtEpochMs: Date.now(), updatedByUid: actor.uid });
    return;
  }
  let currentStatus = String(series.publicationStatus);
  for (let index = 0; index < audienceEpisodes.length; index += 1) {
    const item = audienceEpisodes[index];
    const finalStep = index === audienceEpisodes.length - 1 && currentStatus === 'unpublishing';
    const batch = writeBatch(db);
    batch.update(item.ref, { seriesIsPublished: false, updatedAtEpochMs: Date.now(), updatedByUid: actor.uid });
    audienceCount -= 1;
    batch.update(seriesRef, {
      isPublished: false,
      publicationStatus: finalStep ? 'draft' : 'unpublishing',
      publicCatalogEligible: false,
      rightsExpireAtEpochMs: 0,
      publishedToAudienceEpisodesCount: audienceCount,
      lastMutatedEpisodeId: item.id,
      updatedAtEpochMs: Date.now(),
      updatedByUid: actor.uid,
    });
    await batch.commit();
    currentStatus = 'unpublishing';
  }
  if (audienceCount === 0 && currentStatus !== 'draft') {
    await updateDoc(seriesRef, {
      isPublished: false,
      publicationStatus: 'draft',
      publicCatalogEligible: false,
      rightsExpireAtEpochMs: 0,
      updatedAtEpochMs: Date.now(),
      updatedByUid: actor.uid,
    });
  }
}
