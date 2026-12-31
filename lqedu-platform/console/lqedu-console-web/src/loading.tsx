import { Spin } from 'antd';

/**
 * Umi 异步路由的 Suspense fallback。
 * 顶部轻量进度条即时反馈，中间加载提示延迟 220ms 才淡入，避免快速切页闪白。
 */
export default function RouteLoading() {
  return (
    <div className="lqedu-route-loading" role="status" aria-live="polite" data-route-loading>
      <div className="lqedu-route-progress" aria-hidden="true" />
      <div className="lqedu-route-loading-panel">
        <Spin />
        <span>正在加载页面…</span>
      </div>
    </div>
  );
}
