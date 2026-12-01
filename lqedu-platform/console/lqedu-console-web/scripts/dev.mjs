import { spawn } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';

// 从仓库根读取环境变量，保证前端端口与后端是同一份配置
const envFile = resolve(process.cwd(), '../../../.env');
if (existsSync(envFile)) {
  for (const raw of readFileSync(envFile, 'utf8').split('\n')) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const eq = line.indexOf('=');
    if (eq <= 0) continue;
    const key = line.slice(0, eq).trim();
    const value = line.slice(eq + 1).trim().replace(/^["']|["']$/g, '');
    if (process.env[key] === undefined) process.env[key] = value;
  }
}

process.env.PORT = process.env.LQEDU_CONSOLE_WEB_PORT || '8088';
process.env.HOST = process.env.LQEDU_CONSOLE_WEB_HOST || '127.0.0.1';

const child = spawn('max', ['dev'], {
  stdio: 'inherit',
  env: process.env,
  shell: process.platform === 'win32',
});

child.on('exit', (code) => process.exit(code ?? 0));