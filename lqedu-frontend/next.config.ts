import type { NextConfig } from "next";
import createNextIntlPlugin from "next-intl/plugin";

const withNextIntl = createNextIntlPlugin("./i18n/request.ts");

function toolRewrite(source: string, target?: string) {
  if (!target) return null;
  return {
    source,
    destination: `${target.replace(/\/$/, "")}/:path*`,
  };
}

const nextConfig: NextConfig = {
  async rewrites() {
    // These same-origin paths are consumed by the embedded ToolShell iframes.
    // For iframe embedding, make sure the reverse proxy removes or relaxes
    // upstream X-Frame-Options and CSP frame-ancestors headers.
    return [
      toolRewrite("/tools/jupyter/:path*", process.env.JUPYTERLAB_INTERNAL_URL),
      toolRewrite("/tools/mlflow/:path*", process.env.MLFLOW_INTERNAL_URL),
      toolRewrite("/tools/tensorboard/:path*", process.env.TENSORBOARD_INTERNAL_URL),
    ].filter((rewrite): rewrite is NonNullable<typeof rewrite> => Boolean(rewrite));
  },
};

export default withNextIntl(nextConfig);
