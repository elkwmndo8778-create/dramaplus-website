import assert from 'node:assert/strict';
import test from 'node:test';
import React from 'react';
import { renderToString } from 'react-dom/server';
import { AdminSeriesRightsPanel } from '../../components/AdminSeriesCatalogSection';
import { getAdminProductionCompatibility } from '../adminCatalogService';
import { VerifiedAdminProfile } from '../../types/adminAuth';

const primaryOwner: VerifiedAdminProfile = {
  uid: 'phase3-test-primary-owner',
  email: 'owner@dramaplusapp.com',
  role: 'owner',
  accessLevel: 'primary_owner',
  isOwner: true,
  isPrimaryOwner: true,
  isSecondaryOwner: false,
  ownerGuardChecked: true,
  verifiedAtIso: '2026-12-17T00:00:00.000Z',
};

test('production compatibility report exposes exact allowlists and known blocked fields', () => {
  const report = getAdminProductionCompatibility();
  assert.deepEqual(report.map((item) => item.area), ['series', 'episodes', 'series_rights']);

  const series = report.find((item) => item.area === 'series');
  assert.ok(series);
  assert.ok(series.allowedFields.includes('coverKey'));
  assert.ok(series.blockedFields.includes('publicationStatus'));
  assert.equal(series.status, 'restricted_schema');

  const episodes = report.find((item) => item.area === 'episodes');
  assert.ok(episodes);
  assert.ok(episodes.allowedFields.includes('durationLabel'));
  assert.ok(episodes.blockedFields.includes('isLockedByDefault'));
  assert.equal(episodes.status, 'restricted_schema');

  const rights = report.find((item) => item.area === 'series_rights');
  assert.ok(rights);
  assert.equal(rights.status, 'access_denied');
  assert.deepEqual(rights.allowedFields, []);
});

test('permission-denied rights read renders as access denied, never as a missing document', () => {
  const html = renderToString(
    React.createElement(AdminSeriesRightsPanel, {
      seriesId: 'series_fixture_01',
      rights: {
        status: 'error',
        errorCode: 'permission-denied',
        message: 'Missing or insufficient permissions.',
      },
      profile: primaryOwner,
      lang: 'ar',
    })
  );

  assert.ok(html.includes('data-testid="rights-access-denied"'));
  assert.ok(html.includes('الوصول إلى وثيقة الحقوق محظور'));
  assert.equal(html.includes('لا توجد وثيقة مسجلة'), false);
  assert.equal(html.includes('data-testid="rights-read-error"'), false);
});
