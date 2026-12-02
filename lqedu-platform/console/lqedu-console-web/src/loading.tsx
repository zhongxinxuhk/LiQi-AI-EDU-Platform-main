import { Spin } from 'antd';

/**
 * Umi 异步路由的 Suspense fallback。
 * 仅在页面组件真正加载完成前出现，加载完成即卸载；不覆盖侧栏或顶栏。
 */
export default function RouteLoading() {
  return (
    <div className="lqedu-route-loading" role="status" aria-live="polite" data-route-loading>
      <div className="lqedu-route-loading-panel">
        <Spin size="large" />
        <span>正在加载页面…</span>
      </div>
    </div>
  );
}