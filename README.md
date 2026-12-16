# Drama Plus (`dramaplusapp.com`)

Digital short-drama distribution and streaming platform headquartered in **Kuwait City, Kuwait**.

## Platform Overview

- **Bilingual RTL / LTR Experience**: Full native Arabic (`dir="rtl"`) and English (`dir="ltr"`) support.
- **Pages Included**:
  1. **Home**: Cinematic hero section, featured dramas, curated categories, latest releases, and B2B licensing callout.
  2. **Discover**: Searchable short-drama catalog with interactive genre and distribution model filters.
  3. **Drama Details**: Series poster, synopsis, origin & production dossier, and episode guide.
  4. **Watch**: Interactive HTML5 Canvas procedural cinema preview player with synchronized bilingual subtitles (`AR + EN`), `16:9 Cinema` and `9:16 Vertical` aspect modes, and episode navigation.
  5. **Partnerships**: Exclusive territorial licensing, non-exclusive revenue-sharing frameworks, and technical delivery specifications.
  6. **About Drama Plus**: Corporate overview, Kuwait City hub profile, and platform standards.
  7. **Contact**: Direct licensing desk contact (`licensing@dramaplusapp.com`) and validated B2B inquiry dossier form.
  8. **Privacy Policy & Terms**: Bilingual regulatory and intellectual property governance under State of Kuwait jurisdiction.

## Development & Build

```bash
npm install
npm run dev
npx tsc --noEmit
npm run build
```

### Environment Variables

Define the required Firebase Web client configuration variables in your local `.env` or Cloudflare Workers build environment (see `.env.example`; never commit `.env` files):

- `VITE_FIREBASE_API_KEY`
- `VITE_FIREBASE_AUTH_DOMAIN`
- `VITE_FIREBASE_PROJECT_ID`
- `VITE_FIREBASE_STORAGE_BUCKET`
- `VITE_FIREBASE_MESSAGING_SENDER_ID`
- `VITE_FIREBASE_APP_ID`

## Cloudflare Worker Static Assets Deployment

This site deploys as a **Cloudflare Worker with Static Assets** configured via `wrangler.jsonc` (not Cloudflare Pages):

- **Worker name**: `dramaplus-website`
- **Configuration file**: `wrangler.jsonc`
- **Build command**: `npm run build`
- **Assets directory**: `./dist` (`assets.directory` in `wrangler.jsonc`)
- **SPA Routing**: Handled natively by Cloudflare Worker Static Assets via `"not_found_handling": "single-page-application"` in `wrangler.jsonc` (no `public/_redirects` file required). Direct requests to public routes (`/discover`, `/details`, `/watch`, `/partnerships`, `/about`, `/contact`, `/legal`, `/privacy`, `/terms`) and `/admin` serve `index.html` cleanly, and client-side routing resolves `/admin` (as well as `/admin/*`, `#/admin`, and `?route=admin`) into the Fail-Closed, Read-Only Admin Portal gate.
- **Deployment command** (when authorized for release): `npx wrangler deploy` (using existing Cloudflare Domains & Routes without modifying DNS).

## Internal Reference Files (Non-Published)

Reference Android models/managers (`.kt`) and Firestore Security Rules (`.rules`) used for schema verification are stored outside `public/` under `docs/reference/android-schema/` so they are preserved in the repository without being bundled into `dist/`.

