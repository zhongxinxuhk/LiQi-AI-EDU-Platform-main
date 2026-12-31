import { spawn } from 'node:child_process';

process.env.PORT = '8088';
process.env.HOST = '127.0.0.1';

const child = spawn('max', ['dev'], {
  stdio: 'inherit',
  env: process.env,
  shell: process.platform === 'win32',
});

child.on('exit', (code) => process.exit(code ?? 0));
