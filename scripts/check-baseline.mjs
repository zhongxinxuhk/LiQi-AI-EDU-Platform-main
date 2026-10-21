import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { readFileSync, readdirSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

export const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const migrationDir = 'lqeduBack/src/main/resources/db/migration';
export const digest = text => createHash('sha256').update(text.replace(/\r\n/g, '\n')).digest('hex');

export function checkMigrations(files, frozen) {
  const errors = [];
  const versions = new Set();
  for (const [name, content] of Object.entries(files)) {
    const match = /^V([1-9]\d*)__[^/]+\.sql$/.exec(name);
    if (!match) { errors.push(`Unsupported migration filename: ${name}`); continue; }
    const version = Number(match[1]);
    if (versions.has(version)) errors.push(`Duplicate migration V${version}`);
    versions.add(version);
    if (version <= frozen.lastVersion && !(name in frozen.sha256)) errors.push(`Unexpected historical migration: ${name}`);
  }
  for (const [name, hash] of Object.entries(frozen.sha256)) {
    if (!(name in files) || digest(files[name]) !== hash) errors.push(`Frozen migration changed/missing: ${name}`);
  }
  const sorted = [...versions].sort((a, b) => a - b);
  sorted.forEach((version, index) => { if (version !== index + 1) errors.push(`Migration sequence gap before V${version}`); });
  return errors;
}

export function checkSensitiveFile(name, content) {
  const errors = [];
  const base = path.posix.basename(name);
  if (/^\.env(?:\.|$)/.test(base) && base !== '.env.example') errors.push(`Environment file must not be tracked: ${name}`);
  if (/-----BEGIN (?:RSA |EC |OPENSSH |DSA |ENCRYPTED )?PRIVATE KEY-----/.test(content)) errors.push(`Private key material: ${name}`);
  // Narrow configuration-assignment detector: report locations only, never matched values.
  const assignment = /^\s*(?:export\s+)?(?:LQEDU_[A-Z_]*(?:PASSWORD|SECRET)|POSTGRES_PASSWORD|REDIS_PASSWORD|RABBITMQ_DEFAULT_PASS|BACKEND_ADMIN_PASSWORD|SESSION_SECRET|AUTH_SM2_SEED)\s*=\s*(.+?)\s*$/;
  content.split(/\r?\n/).forEach((line, index) => {
    const match = assignment.exec(line);
    if (!match) return;
    const value = match[1].replace(/^['"]|['"]$/g, '');
    if (value && !/^(?:REPLACE_ME\w*|change-me[\w-]*|\$\{[^}]+\})$/.test(value)) errors.push(`Review literal credential assignment: ${name}:${index + 1}`);
  });
  return errors;
}

export function checkBaseline() {
  const frozen = JSON.parse(readFileSync(path.join(root, 'config/release-baseline.json'), 'utf8'));
  const files = Object.fromEntries(readdirSync(path.join(root, migrationDir)).map(name => [name, readFileSync(path.join(root, migrationDir, name), 'utf8')]));
  const errors = checkMigrations(files, frozen.migrations);
  const git = (...args) => execFileSync('git', args, { cwd: root, encoding: 'utf8' }).trim();
  try { git('merge-base', '--is-ancestor', frozen.sourceCommit, 'HEAD'); }
  catch { errors.push('HEAD does not descend from the agreed dev baseline'); }
  const tracked = git('ls-files', '-z').split('\0').filter(Boolean);
  for (const name of tracked) {
    let content;
    try { content = readFileSync(path.join(root, name), 'utf8'); }
    catch { errors.push(`Tracked file missing: ${name}`); continue; }
    errors.push(...checkSensitiveFile(name, content));
  }
  const pom = readFileSync(path.join(root, 'lqeduBack/pom.xml'), 'utf8');
  if (!pom.includes(`<java.version>${frozen.javaMajor}</java.version>`)) errors.push('POM Java version differs from release baseline');
  const pkg = JSON.parse(readFileSync(path.join(root, 'lqedu-frontend/package.json'), 'utf8'));
  const lock = JSON.parse(readFileSync(path.join(root, 'lqedu-frontend/package-lock.json'), 'utf8'));
  for (const group of ['dependencies', 'devDependencies']) {
    const names = new Set([...Object.keys(pkg[group]), ...Object.keys(lock.packages[''][group])]);
    for (const name of names) if (pkg[group][name] !== lock.packages[''][group][name]) errors.push(`Lockfile mismatch: ${name}`);
  }
  return { errors, frozen, migrationCount: Object.keys(files).length };
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const { errors, migrationCount } = checkBaseline();
  errors.forEach(error => console.error(error));
  console.log(`Baseline: ${errors.length ? 'FAIL' : 'PASS'}; migrations: ${migrationCount}. Checks cover tracked working-tree files, not remote history or live credentials.`);
  process.exitCode = errors.length ? 1 : 0;
}
