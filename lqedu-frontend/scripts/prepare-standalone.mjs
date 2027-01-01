import { cpSync, existsSync, mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

const appName = process.argv[2];
const appRoot = process.cwd();
const standaloneRoot = resolve(appRoot, ".next", "standalone");

if (!existsSync(standaloneRoot)) {
  process.exit(0);
}

const targetAppDir = appName
  ? resolve(standaloneRoot, "apps", appName)
  : standaloneRoot;

const copies = [
  { from: resolve(appRoot, "public"), to: resolve(targetAppDir, "public") },
  { from: resolve(appRoot, ".next", "static"), to: resolve(targetAppDir, ".next", "static") },
  { from: resolve(appRoot, "runtime-config.json"), to: resolve(targetAppDir, "runtime-config.json") },
];

for (const item of copies) {
  if (!existsSync(item.from)) continue;
  mkdirSync(resolve(item.to, ".."), { recursive: true });
  cpSync(item.from, item.to, { recursive: true, force: true });
}

// 同步一份 runtime-config.json 到 standalone 根目录，便于宝塔或宿主机直接编辑
const rootRuntimeCfg = resolve(appRoot, "runtime-config.json");
if (appName && existsSync(rootRuntimeCfg)) {
  cpSync(rootRuntimeCfg, resolve(standaloneRoot, "runtime-config.json"), { force: true });
}

// 生成统一入口 server.js（支持直接在 standalone 根目录执行 node server.js）
if (appName) {
  const entryShim = `const path = require("node:path");
const appDir = path.join(__dirname, "apps", ${JSON.stringify(appName)});
process.chdir(appDir);
require(path.join(appDir, "server.js"));
`;
  writeFileSync(resolve(standaloneRoot, "server.js"), entryShim, "utf8");
}
