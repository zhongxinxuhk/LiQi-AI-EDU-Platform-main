import test from 'node:test';
import assert from 'node:assert/strict';
import { checkMigrations, checkSensitiveFile, digest } from './check-baseline.mjs';

const original = { 'V1__initial.sql': 'select 1;\n' };
const frozen = { lastVersion: 1, sha256: { 'V1__initial.sql': digest(original['V1__initial.sql']) } };
test('migration baseline tolerates checkout CRLF and accepts appended versions', () => {
  assert.deepEqual(checkMigrations({ 'V1__initial.sql': 'select 1;\r\n', 'V2__next.sql': 'select 2;' }, frozen), []);
});
test('migration baseline rejects rewrite, deletion, renumbering, duplicate and gap', () => {
  for (const files of [{}, { 'V1__initial.sql': 'select 9;' }, { 'V1__renamed.sql': 'select 1;\n' },
    { ...original, 'V1__duplicate.sql': '' }, { ...original, 'V3__gap.sql': '' }]) {
    assert.ok(checkMigrations(files, frozen).length > 0);
  }
});
test('tracked environment files are blocked except examples', () => {
  for (const name of ['docker/.env', 'backend/.env.production', '.env.local', 'docker/.env.explame']) assert.ok(checkSensitiveFile(name, '').length);
  assert.deepEqual(checkSensitiveFile('docker/.env.example', 'POSTGRES_PASSWORD=REPLACE_ME_WITH_STRONG_RANDOM_PASSWORD'), []);
});
test('credential detections report locations without values', () => {
  const value = ['synthetic', 'credential', 'fixture'].join('-');
  const findings = checkSensitiveFile('docs/plan.md', `POSTGRES_PASSWORD=${value}`);
  assert.equal(findings.length, 1);
  assert.ok(!findings.join().includes(value));
  assert.deepEqual(checkSensitiveFile('config.txt', 'REDIS_PASSWORD=${REDIS_PASSWORD}'), []);
  assert.ok(checkSensitiveFile('key.txt', ['-----BEGIN ', 'PRIVATE KEY-----'].join('')).length);
});
