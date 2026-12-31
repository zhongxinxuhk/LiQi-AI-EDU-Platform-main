declare module '*.less';
declare module '*.css';
declare module '*.svg';

interface Window {
  __LQEDU_ENV__?: {
    apiBaseUrl?: string;
    loginBaseUrl?: string;
  };
}
