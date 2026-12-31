import { cpSync, existsSync, mkdirSync } from "node:fs";
import { resolve } from "node:path";

const root = process.cwd();
const standaloneDir = resolve(root, ".next", "standalone");

if (!existsSync(standaloneDir)) {
  process.exit(0);
}

const copies = [
  { from: resolve(root, "public"), to: resolve(standaloneDir, "public") },
  { from: resolve(root, ".next", "static"), to: resolve(standaloneDir, ".next", "static") },
  { from: resolve(root, "runtime-config.json"), to: resolve(standaloneDir, "runtime-config.json") },
];

for (const item of copies) {
  if (!existsSync(item.from)) continue;
  mkdirSync(resolve(item.to, ".."), { recursive: true });
  cpSync(item.from, item.to, { recursive: true, force: true });
}
