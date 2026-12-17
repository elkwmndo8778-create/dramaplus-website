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


## Phase 3 codebase audit (branch: feature/admin-content-management-phase3)

The existing Phase 2 implementation was inspected before Phase 3 changes:

- `src/services/adminCatalogService.ts` declares a server-read-only `AdminCatalogReader` interface (list series, list episodes, read series rights); it exposes no create/update/delete methods.
- The same service expects an expanded series lifecycle contract, including publication status, episode counters, public-catalog eligibility, rights holder, and license type.
- Its episode parser expects additional fields such as `durationSeconds`, `isPublished`, `seriesIsPublished`, `isLockedByDefault`, and `unlockCostCoins`.
- Its rights parser and validator expect a `/series_rights/{seriesId}` document with required and optional contract metadata.
- `src/types/adminCatalog.ts` models these expanded catalog, episode, and rights records.
- Existing rights tests exercise expanded rights-document behavior and Primary Owner visibility restrictions.

These expectations do not match the production rules supplied for this review: the supplied series and episode rules enforce smaller exact-key allowlists, and rights documents are denied by the catch-all rule. Therefore the existing catalog reader may encounter permission errors or schema warnings against production even though it has no write methods.

## Safe Phase 3 work boundary

Until the canonical schema and deployed rules are reconciled and approved:

1. Keep catalog and rights operations read-only; do not add Firestore write calls.
2. Do not expose create/edit/delete, publish/unpublish, episode-upload, or rights-save controls as active actions.
3. Preserve the existing Admin Access Gate and Primary Owner restrictions.
4. Add compatibility diagnostics and tests using fixture data only; do not probe production by attempting writes.
5. Keep public catalog routes and Android contracts unchanged.

## Immediate implementation sequence

- Step A: complete a read-path audit against the supplied rules and mark each field as readable, absent, or blocked.
- Step B: implement a non-mutating compatibility status in the admin portal so an authorized operator can distinguish permission-denied rights data from a genuinely missing rights document.
- Step C: add unit tests for exact-key schema mismatches and deny-all rights behavior using mocked readers/fixtures.
- Step D: only after a canonical schema and matching rules are approved, implement content-management mutations and emulator tests.

No application source, Firebase configuration, Firestore rules, production data, Android source, public routes, or deployment settings were changed during this audit.
