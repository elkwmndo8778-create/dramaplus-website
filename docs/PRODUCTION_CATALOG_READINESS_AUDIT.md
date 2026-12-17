# Production Content Readiness Audit

**Audit baseline:** `main` after the Admin publication-controls merge  
**Scope:** Public catalog data flow, demo content isolation, playback behavior, and Firebase compatibility.

## Findings

### 1. Public pages are still driven by bundled demo data

- `src/data/catalog.ts` exports `SAMPLE_CATALOG` as a hard-coded array of fictional series and episodes.
- `src/App.tsx` imports that array and passes it directly to Home and Discover; selected-series and Watch routes also resolve against that same array.
- The app therefore does not currently use Firestore as the public catalog source, even though Firebase is initialized and the admin catalog service reads Firestore.
- The bundled examples explicitly label fictional studios and sample licensing. They must not be represented as licensed productions.

### 2. Existing read-side safeguards should be reused, not bypassed

- `src/services/adminCatalogService.ts` already contains a read-only Firestore catalog reader, parsers, legacy-demo identification, rights/publication validation, and `filterPublicCatalogSeries`.
- The public eligibility guard requires all of: non-demo record, `isPublished === true`, `publicCatalogEligible === true`, `publicationStatus === 'published'`, unexpired rights, at least one published episode, and matching audience-published episode counts.
- This is a useful policy boundary, but the current public React pages consume the separate `DramaSeries` sample shape. A deliberate adapter is needed; passing raw admin records into UI components would be unsafe and type-incompatible.

### 3. The current Watch player is a visual preview, not episode video playback

- `src/components/CinemaPreviewPlayer.tsx` explicitly renders a canvas animation from poster/backdrop artwork and synchronized sample subtitle cues.
- It synthesizes a background audio tone; it does not play an episode video stream.
- The player source comment explicitly says it avoids fabricated external video URLs. Preserve that behavior until a real, validated, authorized episode URL is supplied by the production catalog.
- Do not label the canvas preview as a real episode stream.

### 4. Demo content and production content must remain separate

- Keep `SAMPLE_CATALOG` available only for an explicitly selected demo/development experience and its tests.
- Production public routes should load only records that pass the existing publication and rights checks.
- When no eligible records exist, show an honest empty state rather than silently falling back to demo titles.
- Do not delete existing Firestore records or the legacy demo record as part of this work.

## Safe implementation sequence

1. Add a dedicated public-catalog read service that reads Firestore server-side and reuses the existing strict eligibility guard.
2. Add a tested adapter from validated Firestore series/episode records to the public `DramaSeries` view model. Reject missing or malformed required fields; do not fabricate licensing, cast, studio, subtitles, or video URLs.
3. Make Home, Discover, Details, and Watch consume the same loaded public catalog state.
4. Add loading, read-error, and empty states in Arabic and English. A read failure must not fall back to `SAMPLE_CATALOG`.
5. Keep the demo catalog behind an explicit demo-only route/build flag and visibly mark it as fictional.
6. Add unit tests for eligibility, expired rights, missing rights, demo exclusion, malformed records, empty catalog, and missing video URLs.
7. Run TypeScript, unit tests, Firestore Rules Emulator tests, and production build. Review CI before merge.
8. Deploy only after review. This audit does not publish Firebase Rules, mutate production Firestore, or deploy Cloudflare.

## Compatibility and safety constraints

- Preserve the shared Firestore schema and Android app contract.
- Do not change Firestore Rules in this change.
- Do not weaken owner/admin authorization or publication checks.
- Do not remove records; use unpublish/archive workflows.
- Never invent video URLs or imply that fictional sample titles are licensed content.
- Keep Cloudflare Firebase environment variables and DNS/mail records unchanged.

## Current conclusion

The repository is not yet production-content-ready: its public UI is wired to a bundled demo catalog, while the admin side has a separate Firestore reader and validation model. The next code change should be the tested read-only public adapter and unified public data state, not a destructive cleanup or a blind replacement of the sample array.
