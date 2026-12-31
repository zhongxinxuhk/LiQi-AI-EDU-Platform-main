declare module '*.less';
declare module '*.css';
declare module '*.svg';
declare module 'sm-crypto';

interface Window {
  __LQEDU_ENV__?: {
    apiBaseUrl?: string;
    loginBaseUrl?: string;
  };
}
