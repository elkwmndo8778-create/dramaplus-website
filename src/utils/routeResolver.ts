import { PageRoute } from '../types/drama';

export const PATH_TO_ROUTE: Record<string, PageRoute> = {
  '/': 'home',
  '/home': 'home',
  '/discover': 'discover',
  '/details': 'details',
  '/watch': 'watch',
  '/partnerships': 'partnerships',
  '/about': 'about',
  '/features': 'about',
  '/contact': 'contact',
  '/legal': 'legal',
  '/privacy': 'legal',
  '/terms': 'legal',
  '/admin': 'admin',
};

export const ROUTE_TO_PATH: Record<PageRoute, string> = {
  home: '/',
  discover: '/discover',
  details: '/details',
  watch: '/watch',
  partnerships: '/partnerships',
  about: '/about',
  contact: '/contact',
  legal: '/legal',
  admin: '/admin',
};

// Strictly public routes only — 'admin' is NEVER read from or written to localStorage.
export const PUBLIC_PERSISTABLE_ROUTES: Exclude<PageRoute, 'admin'>[] = [
  'home',
  'discover',
  'details',
  'watch',
  'partnerships',
  'about',
  'contact',
  'legal',
];

export interface RouteLocationLike {
  pathname: string;
  search?: string;
  hash?: string;
}

function normalizePath(rawPath: string): string {
  const trimmed = rawPath.trim().toLowerCase();
  if (!trimmed || trimmed === '/') {
    return '/';
  }
  const withLeadingSlash = trimmed.startsWith('/') ? trimmed : `/${trimmed}`;
  const withoutTrailingSlash = withLeadingSlash.replace(/\/+$/, '');
  return withoutTrailingSlash || '/';
}

function matchPathToRoute(rawPath: string): PageRoute | null {
  const cleanPath = normalizePath(rawPath);
  if (cleanPath === '/admin' || cleanPath.startsWith('/admin/')) {
    return 'admin';
  }
  if (cleanPath !== '/' && PATH_TO_ROUTE[cleanPath]) {
    return PATH_TO_ROUTE[cleanPath];
  }
  return null;
}

function matchHashToRoute(rawHash: string | undefined): PageRoute | null {
  if (!rawHash) {
    return null;
  }
  const hashBody = rawHash.replace(/^#/, '').split('?')[0].trim();
  if (!hashBody) {
    return null;
  }
  return matchPathToRoute(hashBody);
}

function matchSearchToRoute(rawSearch: string | undefined): PageRoute | null {
  if (!rawSearch) {
    return null;
  }
  try {
    const params = new URLSearchParams(rawSearch);
    const explicitRoute = params.get('route') ?? params.get('page');
    if (explicitRoute) {
      const matched = matchPathToRoute(explicitRoute);
      if (matched) {
        return matched;
      }
      const lower = explicitRoute.trim().toLowerCase();
      if (lower === 'home') {
        return 'home';
      }
    }
    if (params.has('admin')) {
      const val = (params.get('admin') ?? '').trim().toLowerCase();
      if (val !== '0' && val !== 'false') {
        return 'admin';
      }
    }
  } catch {
    // Ignore malformed search query
  }
  return null;
}

/**
 * Resolves an explicit route from pathname, hash (`#/admin`), or query (`?route=admin` / `?admin`).
 * Returns `null` when the URL points to root `/` without explicit hash/query routing so callers
 * can distinguish root from explicit navigation.
 */
export function resolveExplicitRouteFromLocation(
  loc: RouteLocationLike
): PageRoute | null {
  const fromPath = matchPathToRoute(loc.pathname || '/');
  if (fromPath) {
    return fromPath;
  }

  const fromHash = matchHashToRoute(loc.hash);
  if (fromHash) {
    return fromHash;
  }

  const fromSearch = matchSearchToRoute(loc.search);
  if (fromSearch) {
    return fromSearch;
  }

  return null;
}

/**
 * Resolves the initial SPA route on boot.
 * Explicit URL routes (including `/admin`, `/admin/*`, `#/admin`, `?route=admin`, `?admin`)
 * always take precedence over persisted public routes.
 * `'admin'` is NEVER restored from `savedPublicRoute`.
 */
export function resolveInitialRoute(
  loc: RouteLocationLike,
  savedPublicRoute: string | null
): PageRoute {
  const explicit = resolveExplicitRouteFromLocation(loc);
  if (explicit) {
    return explicit;
  }

  if (
    savedPublicRoute &&
    PUBLIC_PERSISTABLE_ROUTES.includes(
      savedPublicRoute as Exclude<PageRoute, 'admin'>
    )
  ) {
    return savedPublicRoute as Exclude<PageRoute, 'admin'>;
  }

  return 'home';
}

/**
 * Builds the canonical URL for history synchronization while preserving unrelated query
 * parameters (e.g. Preview host params) and removing consumed route-selector params/hashes.
 */
export function buildSyncedRouteUrl(
  route: PageRoute,
  loc: RouteLocationLike
): string {
  const targetPath = ROUTE_TO_PATH[route] || '/';
  let nextSearch = '';

  if (loc.search) {
    try {
      const params = new URLSearchParams(loc.search);
      params.delete('route');
      params.delete('page');
      params.delete('admin');
      const serialized = params.toString();
      if (serialized) {
        nextSearch = `?${serialized}`;
      }
    } catch {
      nextSearch = '';
    }
  }

  return `${targetPath}${nextSearch}`;
}
