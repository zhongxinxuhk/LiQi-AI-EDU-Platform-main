import path from "node:path";
import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

const rootDir = path.dirname(fileURLToPath(import.meta.url));

export default defineConfig({
  resolve: {
    alias: {
      "@": rootDir,
      // Next 运行时把 "server-only" 解析为空模块（构建期阻断客户端引入）；
      // vitest 没有这层内建解析，显式指向空桩，server-only 模块才可被单测。
      "server-only": path.join(rootDir, "tests/stubs/server-only.ts"),
    },
  },
  test: {
    environment: "node",
    include: ["tests/**/*.test.ts"],
  },
});