import { spawnSync, execFileSync } from 'node:child_process';
import { mkdirSync, openSync, closeSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { checkBaseline, root } from './check-baseline.mjs';

const { errors, frozen } = checkBaseline();
if (Number(process.versions.node.split('.')[0]) !== frozen.nodeMajor) errors.push(`Use Node ${frozen.nodeMajor}.x`);
if (errors.length) { errors.forEach(error => console.error(error)); process.exit(1); }
const git = (...args) => execFileSync('git', args, { cwd: root, encoding: 'utf8' }).trim();
const evidenceDir = path.join(root, '.release-evidence', new Date().toISOString().replace(/[:.]/g, '-'));
mkdirSync(evidenceDir, { recursive: true });
const initialStatus = git('status', '--porcelain', '--untracked-files=normal');
const evidence = { commit: git('rev-parse', 'HEAD'), branch: git('branch', '--show-current'),
  startedAt: new Date().toISOString(), cleanAtStart: !initialStatus, node: process.version,
  passed: false, releaseReady: false, steps: [], scope: 'Repository verification only; browser uses an HTTP fixture, not a live Java deployment.' };
const save = () => writeFileSync(path.join(evidenceDir, 'result.json'), JSON.stringify(evidence, null, 2) + '\n');
const run = (name, command, args, cwd = root) => {
  const log = path.join(evidenceDir, `${name}.log`);
  console.log(`Running ${name}; log: ${log}`);
  const fd = openSync(log, 'w');
  // Commands and arguments below are fixed, never constructed from user input or secrets.
  const result = process.platform === 'win32' && ['mvn', 'npm', 'npx'].includes(command)
    ? spawnSync(process.env.ComSpec || 'cmd.exe', ['/d', '/s', '/c', [command, ...args].join(' ')], { cwd, stdio: ['ignore', fd, fd] })
    : spawnSync(command, args, { cwd, stdio: ['ignore', fd, fd] });
  closeSync(fd);
  evidence.steps.push({ name, exitCode: result.status, error: result.error?.message });
  save();
  if (result.status !== 0) throw new Error(`${name} failed. See ${log}`);
};
try {
  const version = process.platform === 'win32'
    ? execFileSync(process.env.ComSpec || 'cmd.exe', ['/d', '/s', '/c', 'mvn -version'], { encoding: 'utf8' })
    : execFileSync('mvn', ['-version'], { encoding: 'utf8' });
  evidence.maven = version.replace(/\x1b\[[0-9;]*m/g, '');
  if (!/Apache Maven 3\.9\./.test(evidence.maven) || !/Java version: 17[.,]/.test(evidence.maven)) throw new Error('Gate requires Maven 3.9.x running on JDK 17');
  run('baseline-tests', process.execPath, ['--test', 'scripts/check-baseline.test.mjs']);
  const frontend = path.join(root, 'lqedu-frontend');
  run('frontend-install', 'npm', ['ci'], frontend);
  run('dependency-audit', 'npm', ['audit', '--audit-level=high', '--json'], frontend);
  run('backend-verify', 'mvn', ['-B', 'verify'], path.join(root, 'lqeduBack'));
  run('frontend-test', 'npm', ['test'], frontend);
  run('frontend-types', 'npx', ['--no-install', 'tsc', '--noEmit'], frontend);
  run('frontend-lint', 'npm', ['run', 'lint'], frontend);
  run('frontend-build', 'npm', ['run', 'build'], frontend);
  run('browser-fixture', process.execPath, ['scripts/application-browser-smoke.mjs'], frontend);
  if (git('rev-parse', 'HEAD') !== evidence.commit || git('status', '--porcelain', '--untracked-files=normal') !== initialStatus) throw new Error('Repository changed during verification; rerun against the final commit');
  evidence.passed = true;
  // A production release additionally requires the external deployment checklist.
  console.log('Repository gate passed. Complete the deployment checklist before release.');
} catch (error) {
  evidence.failure = error.message;
  console.error(error.message);
  process.exitCode = 1;
} finally {
  evidence.finishedAt = new Date().toISOString();
  save();
  console.log(`Evidence: ${path.join(evidenceDir, 'result.json')}`);
}
