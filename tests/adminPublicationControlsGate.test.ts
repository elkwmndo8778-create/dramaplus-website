import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { test } from 'node:test';
import assert from 'node:assert/strict';

test('audience publication controls remain fail-closed until production rules are verified', () => {
  const source = readFileSync(
    resolve(process.cwd(), 'src/components/AdminContentManagementSection.tsx'),
    'utf8',
  );

  assert.match(source, /const PUBLICATION_CONTROLS_ENABLED = false;/);
  assert.match(
    source,
    /disabled=\{busy \|\| !PUBLICATION_CONTROLS_ENABLED\} onClick=\{\(\) => void run\(\(\) => publishAdminSeries/,
  );
  assert.match(
    source,
    /disabled=\{busy \|\| !PUBLICATION_CONTROLS_ENABLED\} onClick=\{\(\) => void run\(\(\) => unpublishAdminSeries/,
  );
  assert.match(source, /deployed production Firestore rules are independently verified/i);
});
