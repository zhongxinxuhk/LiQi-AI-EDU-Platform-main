export interface RuntimeEnv {
  apiBaseUrl: string;
  loginBaseUrl: string;
}

const DEFAULT_ENV: RuntimeEnv = {
  apiBaseUrl: 'http://127.0.0.1:8099',
  loginBaseUrl: 'http://127.0.0.1:3000',
};

export function getRuntimeEnv(): RuntimeEnv {
  const custom = typeof window !== 'undefined' ? window.__LQEDU_ENV__ : undefined;
  const apiBaseUrl = (custom?.apiBaseUrl ?? DEFAULT_ENV.apiBaseUrl).trim().replace(/\/+$/, '');
  const loginBaseUrl = (custom?.loginBaseUrl ?? DEFAULT_ENV.loginBaseUrl).trim().replace(/\/+$/, '');
  return {
    apiBaseUrl: apiBaseUrl || DEFAULT_ENV.apiBaseUrl,
    loginBaseUrl: loginBaseUrl || DEFAULT_ENV.loginBaseUrl,
  };
}

export function apiUrl(path: string): string {
  if (/^https?:\/\//i.test(path)) {
    return path;
  }
  const normalized = path.startsWith('/') ? path : `/${path}`;
  return `${getRuntimeEnv().apiBaseUrl}${normalized}`;
}
