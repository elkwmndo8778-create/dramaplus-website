# Phase 3 — Production Firestore Compatibility Gate

## Scope
This report compares the Firestore rules pasted from the Firebase Console by the project owner with the Phase 2 admin catalog contract and the Android model contract. It does not modify Firebase, Firestore data, Android, public website pages, or production rules.

## Verified production rules supplied by owner
The supplied rules define:
- `/series/{seriesId}`: reads require authentication; create/update require `isAdmin()` and an exact `isValidSeriesDoc` schema; delete is allowed to admins.
- `/series/{seriesId}/episodes/{episodeId}`: reads require authentication; create/update require `isAdmin()` and an exact `isValidEpisodeDoc` schema; delete is allowed to admins.
- `/series_rights/{seriesId}`: no explicit match exists, so the final deny-all rule blocks all reads and writes.
- Series and episode documents are constrained with `keys().hasOnly(...)`, so additional fields are rejected.

## Compatibility findings

### Series schema
The production rule permits only:
`seriesId, title, category, description, coverKey, rating, isFeatured, isExclusive, updatedByUid, updatedAtEpochMs`.

The current Phase 2 catalog parser and the Android `ShortSeries`/catalog contract also use fields such as publication state, coverImageUrl, releaseYear, cast, director, ageRating, viewsCount, rightsHolder, licenseType, and episode counters. These cannot be written under the supplied production rule.

### Episode schema
The production rule permits only:
`episodeId, seriesId, episodeNumber, title, synopsis, durationLabel, videoUrl, updatedByUid, updatedAtEpochMs`.

The current Android/Phase 2 episode contract also includes durationSeconds, isPublished, seriesIsPublished, isLockedByDefault, unlockCostCoins, and other metadata. These fields are rejected by the production rule's exact-key check.

### Rights schema
There is no `match /series_rights/{seriesId}` in the supplied production rules. The catch-all deny rule blocks the Phase 2 rights reader and any rights-management form.

### Authorization
The supplied `isAdmin()` permits enabled `owner` and `admin` documents. It does not verify `app_config/owner_guard` or a primary-owner UID. The separate `isOwnerAdmin()` check is used for admin-document and selected configuration operations, not for series or episode writes.

## Phase 3 implementation decision
Do not enable Firestore writes or publish/unpublish controls against this contract. Doing so would either fail validation or create records that cannot satisfy the current Phase 2/Android contract.

Safe implementation work can proceed only in isolated UI/types/tests that remain non-writing until a single canonical schema and matching deployed rules are approved. The production rules must not be silently expanded by this phase.

## Required resolution before write operations
1. Confirm whether the pasted rules are the intended production baseline or an older ruleset.
2. Approve one canonical series and episode document schema matching the current Android contract.
3. Decide and approve the `series_rights` access policy, including whether writes are Primary Owner-only and how Primary Owner is verified.
4. Prepare Firestore Emulator tests against the exact proposed rules and test both allowed and denied operations.
5. Only after review and explicit approval, deploy rules separately from website code.

## Safety boundary
No Firestore rules, production documents, Firebase Auth records, Android code, public website routes, or production deployments were changed by this report.
