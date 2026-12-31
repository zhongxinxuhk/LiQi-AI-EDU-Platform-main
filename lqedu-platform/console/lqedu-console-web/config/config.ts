import { defineConfig } from '@umijs/max';
import { existsSync, readFileSync } from 'node:fs';
import http from 'node:http';
import https from 'node:https';
import { resolve } from 'node:path';

// 只读取本前端模块的环境变量，服务间不再共享仓库根配置
function loadLocalEnv() {
  const file = resolve(process.cwd(), '.env');
  if (!existsSync(file)) return;
  for (const raw of readFileSync(file, 'utf8').split('\n')) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const eq = line.indexOf('=');
    if (eq <= 0) continue;
    const key = line.slice(0, eq).trim();
    const value = line.slice(eq + 1).trim().replace(/^["']|["']$/g, '');
    if (process.env[key] === undefined) process.env[key] = value;
  }
}
loadLocalEnv();

const apiTarget = process.env.LQEDU_CONSOLE_API_TARGET || 'http://127.0.0.1:8099';
const loginBaseUrl = process.env.LQEDU_LOGIN_BASE_URL || 'http://127.0.0.1:3000';

// 禁用上游代理连接池复用，避免 Node 20+ 与 Spring Boot Tomcat keep-alive 竞态触发 ECONNRESET / socket hang up
const proxyAgent = apiTarget.startsWith('https://')
  ? new https.Agent({ keepAlive: false })
  : new http.Agent({ keepAlive: false });

const proxyOptions = {
  target: apiTarget,
  changeOrigin: true,
  agent: proxyAgent,
  timeout: 30000,
  proxyTimeout: 30000,
  onError(err: Error, _req: http.IncomingMessage, res: http.ServerResponse) {
    if (!res.headersSent) {
      res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
    }
    if (!res.writableEnded) {
      res.end(
        JSON.stringify({
          code: 'CONSOLE_UPSTREAM_UNAVAILABLE',
          message: `基座控制服务暂不可达（${err.message}），请确认 lqedu-console-api (${apiTarget}) 已启动`,
        }),
      );
    }
  },
};

export default defineConfig({
  define: {
    LQEDU_LOGIN_BASE_URL: loginBaseUrl,
  },
  title: 'FORGE AI LAB 砺器 · 人工智能实验室',
  favicons: ['/favicon.svg'],
  antd: {
    configProvider: {
      theme: {
        token: { colorPrimary: '#1677ff', borderRadius: 8 },
      },
    },
    // 使用 low hashPriority (:where)，避免 AntD v5 / ProComponents 运行时 CSS-in-JS 覆盖或闪跳全局样式
    styleProvider: {
      hashPriority: 'low',
    },
  },
  access: {},
  model: {},
  initialState: {},
  layout: {
    title: 'FORGE AI LAB 砺器 · 人工智能实验室',
    locale: false,
  },
  // MFSU eager 会把 antd 暴露成绝对路径，而入口仍按 ./antd 加载，导致白屏。
  // 控制台页面量不大，关闭 MFSU 换取稳定的开发启动。
  mfsu: false,
  routes: [
    { path: '/', redirect: '/welcome' },
    {
      path: '/user',
      layout: false,
      routes: [{ path: '/user/login', component: './User/Login' }],
    },
    { name: '概览', path: '/welcome', component: './Welcome', icon: 'DashboardOutlined' },
    { name: '服务项', path: '/services', component: './Services', icon: 'ApiOutlined' },
    { name: '身份供应商', path: '/iam', component: './IdpProviders', icon: 'SafetyCertificateOutlined' },
    { name: '通知管理', path: '/notifications', component: './Notifications', icon: 'BellOutlined' },
    { name: '数据源', path: '/datasource', component: './Datasource', icon: 'DatabaseOutlined' },
    { name: '中间件', path: '/middleware', component: './Middleware', icon: 'ClusterOutlined' },
    { name: '算力节点', path: '/compute', component: './Compute', icon: 'CloudServerOutlined' },
    { name: '对象存储', path: '/storage', component: './Storage', icon: 'CloudOutlined' },
    { name: '任务中心', path: '/tasks', component: './Tasks', icon: 'DeploymentUnitOutlined' },
    { name: '告警与 SLO', path: '/alerts', component: './Alerts', icon: 'AlertOutlined' },
    { name: '审计与密钥', path: '/audit', component: './Audit', icon: 'AuditOutlined' },
    { name: '系统管理', path: '/system-admin', component: './SystemAdmin', icon: 'SettingOutlined' },
    { name: '系统信息', path: '/system-info', component: './SystemInfo', icon: 'InfoCircleOutlined' },
  ],
  proxy: {
    '/api': proxyOptions,
    '/actuator': proxyOptions,
  },
  npmClient: 'npm',
  hash: true,
});
