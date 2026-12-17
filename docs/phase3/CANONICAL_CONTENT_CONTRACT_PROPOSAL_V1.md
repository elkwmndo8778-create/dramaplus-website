# Drama Plus Canonical Content Contract — Proposal v1

Status: PROPOSED / NOT DEPLOYED
Owner approval required before changing production Firestore rules or writing content.
Scope: website Admin Portal + Android catalog + Firestore series, episodes, and series rights.

## 1. Authority and evidence

This proposal reconciles three distinct inputs:
1. Production Firestore rules supplied by the project owner for the deployed ruleset dated 2026-12-07. These rules are the current production authority.
2. Android model snapshot in `docs/reference/android-schema/DramaModels_f3178c80.kt`.
3. Website Admin Portal types and read-only service in `src/types/adminCatalog.ts` and `src/services/adminCatalogService.ts`.

Important: the checked-in Android rules snapshot `docs/reference/android-schema/firestore_8eb97a23.rules` contains a richer series/episode lifecycle and Primary Owner rights match, but it is not proof that those rules are deployed. It conflicts with the owner-supplied production rules. Do not deploy or treat the snapshot as live rules.

## 2. Canonical document paths

- `series/{seriesId}`: series metadata and publication lifecycle.
- `series/{seriesId}/episodes/{episodeId}`: episode metadata, stream reference and access policy.
- `series_rights/{seriesId}`: Primary Owner-only commercial rights record.
- Rights data must never be copied into public series or episode documents except for explicitly approved, non-sensitive derived display fields.

Document IDs must equal their embedded `seriesId` / `episodeId`. IDs are immutable after creation.

## 3. Proposed Series schema

Required:
- `seriesId: string`
- `title: string`
- `category: string`
- `description: string`
- `coverKey: string`
- `rating: number`
- `isFeatured: boolean`
- `isExclusive: boolean`
- `updatedByUid: string`
- `updatedAtEpochMs: integer`
- `publicationStatus: 'draft' | 'published' | 'archived'`
- `isPublished: boolean`
- `publicCatalogEligible: boolean`
- `releaseYear: integer`
- `cast: string[]`
- `director: string`
- `ageRating: string`
- `coverImageUrl: string`
- `rightsExpireAtEpochMs: integer`
- `rightsHolder: string`
- `licenseType: 'original' | 'exclusive_license' | 'non_exclusive_license'`
- `totalEpisodesCount: integer`
- `publishedEpisodesCount: integer`
- `publishedToAudienceEpisodesCount: integer`

Optional, only if both clients and rules explicitly adopt them:
- `tagline`, `secondaryCategory`, `viewsCount`, `viewsCountLabel`, `publishedAtEpochMs`, `lastPublishedBatchIndex`, `totalPublishBatches`, `lastMutatedEpisodeId`.

Invariants:
- `isPublished == (publicationStatus == 'published')`.
- A new series starts draft, not publicly eligible, with zero episode counters.
- `publishedEpisodesCount <= totalEpisodesCount`.
- `publishedToAudienceEpisodesCount <= publishedEpisodesCount).
- A series cannot be public unless rights are valid for the current time and the publishing actor has the required role.
- Do not expose contract references, internal notes, licensor contacts, or contract hashes in public series documents.

## 4. Proposed Episode schema

Required:
- `episodeId: string`
- `seriesId: string`
- `episodeNumber: integer`
- `title: string`
- `synopsis: string`
- `durationLabel: string`
- `durationSeconds: integer`
- `videoUrl: string` (HTTPS only; validated provider URL)
- `isPublished: boolean`
- `seriesIsPublished: boolean`
- `isLockedByDefault: boolean`
- `unlockCostCoins: integer`
- `updatedByUid: string`
- `updatedAtEpochMs: integer`

Invariants:
- Embedded IDs must match document path.
- `durationSeconds > 0`.
- Explicit free episode: `isLockedByDefault == false` and `unlockCostCoins == 0`.
- Explicit locked episode: `isLockedByDefault == true` and `unlockCostCoins` is within 1..10000.
- Missing, malformed, or contradictory lock metadata fails closed; never infer free access.
- Episode publication cannot precede parent series publication. Parent counters must be updated atomically with episode lifecycle transitions.
- Video URLs must be HTTPS and allowlisted/validated; do not accept arbitrary URL schemes or credentials.

## 5. Proposed Series Rights schema

Path: `series_rights/{seriesId}`. Access: Primary Owner only, enforced by Firestore rules and server-side authorization.

Required:
- `seriesId: string`
- `rightsHolder: string`
- `licenseType: 'original' | 'exclusive_license' | 'non_exclusive_license'`
- `contractReferenceNumber: string`
- `contractSummaryAndTerms: string`
- `authorizedRegions: string`
- `licenseValidFromEpochMs: integer`
- `licenseExpiresAtEpochMs: integer | null`
- `updatedByUid: string`
- `updatedAtEpochMs: integer`

Optional:
- `contractDocumentSha256: string`
- `licensorContactEmail: string`
- `internalNotes: string`

Invariants:
- Rights document ID equals `seriesId`.
- Expiry, when present, must be after valid-from.
- `internalNotes`, contact email, contract reference and contract summary remain Primary Owner-only.
- Rights expiration must be reflected in the server-side publication decision; client-only checks are insufficient.


## 5A. Approved Primary Owner authorization decision

Owner decision: APPROVED for an independent Primary Owner identity, separate from the generic `role: 'owner'` role.

For the isolated Phase 3 Emulator fixture, Primary Owner authorization requires all of:
- Authenticated caller.
- `admins/{uid}` exists, is enabled, and has `role == 'owner'`.
- `admins/{uid}.isPrimaryOwner == true`.
- `app_config/owner_guard.primaryOwnerUid == request.auth.uid`.

A generic owner, admin, or a profile carrying only `isPrimaryOwner: true` without a matching guard MUST NOT access `series_rights/{seriesId}`. Missing or mismatched guard data fails closed. The guard is a single-UID authority; a generic owner role does not confer Primary Owner status.

Evidence boundary: this decision authorizes the Phase 3 proposal and isolated Emulator fixture only. The richer checked-in Android rules snapshot is a reference, not production deployment evidence. The owner-supplied deployed rules still have no rights match and do not enforce this independent Primary Owner check. Production Firebase rules, admin records, owner_guard data, and Auth claims remain unchanged until separately reviewed and explicitly approved for deployment.

## 5B. Lifecycle and publication validation findings

The isolated Emulator fixture now requires:
- New series documents to start as draft.
- Series status transitions to follow draft → published → archived; published cannot revert to draft and archived cannot be reactivated.
- Publishing to require a valid, currently active rights record, public-catalog eligibility, and at least one published episode.
- Episode publication metadata to match the parent series state using `getAfter()`, allowing a coordinated atomic batch while rejecting contradictory standalone episode writes.

Important limitation: Firestore Security Rules cannot independently enumerate every affected episode in a subcollection to prove aggregate episode counters are exact. The Emulator rules validate counter ranges and the publication batch contract, but exact counter derivation must be performed in a trusted transactional backend (Cloud Function/Cloud Run) or by a rigorously controlled atomic writer. Do not claim the counters are fully protected until that backend contract and tests exist.

## 6. Production mismatch matrix

| Area | Owner-supplied deployed rules | Proposed contract | Result |
|---|---|---|---|
| Series | Exact allowlist of 10 fields | Expanded lifecycle and catalog fields | INCOMPATIBLE |
| Episodes | Exact allowlist of 9 fields | Publication, duration seconds and lock metadata added | INCOMPATIBLE |
| Rights | No match; catch-all deny | Primary Owner-only rights document | BLOCKED |
| Admin auth | enabled admin/owner | Existing owner/admin policy plus Primary Owner for rights | Requires exact rules review |
| Android reader | expects expanded model fields | Expanded contract | Cannot be fully supported by deployed allowlists |
| Website admin | expects expanded model and rights | Expanded contract | Read-only diagnostics only until rules align |

The separate checked-in Android rules snapshot contains richer lifecycle and rights rules, but is not deployment evidence. Do not replace production rules with it wholesale.

## 7. Safe rollout plan

Phase A — schema approval:
- Owner approves field names, types, optionality, license enum, public/private separation and role matrix.
- Compare against the actual current Android source and the actual deployed rules export.
- Resolve whether rights are managed in Firestore or in a trusted backend.

Phase B — emulator contract:
- Create fixture-only rules tests for admin/non-admin/Primary Owner access.
- Test exact-key rejection, ID immutability, state transitions, parent counter synchronization, rights expiry and fail-closed episode locks.
- No production writes and no production rule edits.

Phase C — compatibility release:
- Deploy rules only after explicit approval and a reviewed rollback copy.
- Keep website mutations disabled until deployed rules version is verified.
- Read-only diagnostics remain available.

Phase D — admin mutations:
- Enable draft series creation and episode management first.
- Rights write operations remain Primary Owner-only.
- Publish/unpublish requires atomic server-side validation of rights and episode counters.
- Delete is restricted to empty draft series with no dependent rights/stats.

## 8. Explicit non-goals for this commit

- No Firestore rules change.
- No production data migration or writes.
- No website or Android deployment.
- No activation of create/edit/delete/publish controls.
- No assumption that the checked-in Android rules snapshot is deployed.

Approval required: the project owner must approve this contract and the production rules rollout plan before implementation of mutations.
