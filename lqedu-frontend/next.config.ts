import type { NextConfig } from "next";

const SERVER_ENV_NAMES = [
  "BACKEND_API_URL",
  "BACKEND_API_INTERNAL_URL",
  "BACKEND_API_PUBLIC_URL",
  "BACKEND_ADMIN_USERNAME",
  "BACKEND_ADMIN_PASSWORD",
  "SESSION_SECRET",
  "AUTH_SM2_SEED",
  "CHAOXING_OAUTH_URL",
] as const;

const defineServer: Record<string, string> = {};

for (const name of SERVER_ENV_NAMES) {
  const value = process.env[name];
  if (value) {
    defineServer[`process.env.${name}`] = value;
  }
}

const nextConfig: NextConfig = {
  compiler: {
    defineServer,
  },
};

export default nextConfig;
