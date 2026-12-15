import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildSyncedRouteUrl,
  resolveExplicitRouteFromLocation,
  resolveInitialRoute,
} from '../routeResolver';

test('resolves /admin, /admin/, uppercase, and nested /admin/* paths to admin route', () => {
  assert.equal(resolveInitialRoute({ pathname: '/admin' }, 'discover'), 'admin');
  assert.equal(resolveInitialRoute({ pathname: '/admin/' }, 'discover'), 'admin');
  assert.equal(resolveInitialRoute({ pathname: '/ADMIN' }, 'home'), 'admin');
  assert.equal(
    resolveInitialRoute({ pathname: '/admin/dashboard' }, 'home'),
    'admin'
  );
});

test('resolves hash (#/admin, #admin) and query (?route=admin, ?admin) for AI Studio Preview access', () => {
  assert.equal(
    resolveInitialRoute({ pathname: '/', hash: '#/admin' }, 'discover'),
    'admin'
  );
  assert.equal(
    resolveInitialRoute({ pathname: '/', hash: '#admin' }, 'discover'),
    'admin'
  );
  assert.equal(
    resolveInitialRoute({ pathname: '/', search: '?route=admin' }, 'discover'),
    'admin'
  );
  assert.equal(
    resolveInitialRoute({ pathname: '/', search: '?admin=1' }, 'discover'),
    'admin'
  );
  assert.equal(
    resolveExplicitRouteFromLocation({ pathname: '/', hash: '#/admin/' }),
    'admin'
  );
});

test('Fail Closed: never restores admin route from tampered localStorage on root URL', () => {
  assert.equal(resolveInitialRoute({ pathname: '/' }, 'admin'), 'home');
  assert.equal(
    resolveInitialRoute({ pathname: '/', search: '?admin=false' }, 'admin'),
    'home'
  );
});

test('preserves public route persistence and unrelated query params during URL sync', () => {
  assert.equal(resolveInitialRoute({ pathname: '/' }, 'discover'), 'discover');
  assert.equal(
    buildSyncedRouteUrl('admin', {
      pathname: '/',
      search: '?route=admin&preview=1',
      hash: '#/admin',
    }),
    '/admin?preview=1'
  );
  assert.equal(
    buildSyncedRouteUrl('home', {
      pathname: '/admin',
      search: '?admin=1',
      hash: '#/admin',
    }),
    '/'
  );
});
