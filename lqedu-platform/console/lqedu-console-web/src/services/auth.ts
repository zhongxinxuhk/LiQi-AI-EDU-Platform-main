import { apiUrl } from '@/config/env';

const TOKEN_KEY = 'lqedu_console_token';

export interface LoginResult {
  token: string;
  username: string;
  roles: string[];
  expiresAt: number;
}

export interface Profile {
  username: string;
  roles: string[];
  expiresAt: number;
}

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string) {
  localStorage.setItem(TOKEN_KEY, token);
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY);
}

export function authHeaders(): Record<string, string> {
  const token = getToken();
  return token ? { Authorization: `Bearer ${token}` } : {};
}

export async function fetchPublicKey(): Promise<string> {
  const res = await fetch(apiUrl('/api/v1/auth/public-key'));
  if (!res.ok) throw new Error('无法获取加密公钥');
  const data = (await res.json()) as { publicKey: string };
  return data.publicKey;
}

export async function login(username: string, passwordCipher: string): Promise<LoginResult> {
  const res = await fetch(apiUrl('/api/v1/auth/login'), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password: passwordCipher }),
  });
  const data = (await res.json()) as LoginResult & { message?: string };
  if (!res.ok) throw new Error(data?.message || '登录失败');
  return data;
}

export async function fetchMe(): Promise<Profile> {
  const res = await fetch(apiUrl('/api/v1/auth/me'), { headers: authHeaders() });
  if (!res.ok) throw new Error('登录状态已失效');
  return (await res.json()) as Profile;
}