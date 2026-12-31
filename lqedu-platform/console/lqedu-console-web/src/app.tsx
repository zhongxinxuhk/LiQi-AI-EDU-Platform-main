import { LogoutOutlined } from '@ant-design/icons';
import type { RunTimeLayoutConfig } from '@umijs/max';
import { history, useLocation } from '@umijs/max';
import { Button, message, Modal } from 'antd';
import { useEffect, useState, type ReactNode } from 'react';
import TaskPanel from '@/components/TaskPanel';
import { SYSTEM_INFO } from '@/constants/system';
import { clearToken, fetchMe, getToken } from '@/services/auth';

export interface InitialState {
  name?: string;
  roles?: string[];
  token?: string;
}

let routesPrefetched = false;

/** 空闲时预热各菜单页异步分包，避免首次点击菜单时出现白屏或加载态闪烁 */
function prefetchConsoleRoutes() {
  if (routesPrefetched) return;
  routesPrefetched = true;
  const loaders = [
    () => import('@/pages/Services'),
    () => import('@/pages/IdpProviders'),
    () => import('@/pages/Notifications'),
    () => import('@/pages/Datasource'),
    () => import('@/pages/Middleware'),
    () => import('@/pages/Compute'),
    () => import('@/pages/Storage'),
    () => import('@/pages/Tasks'),
    () => import('@/pages/Alerts'),
    () => import('@/pages/Audit'),
    () => import('@/pages/SystemAdmin'),
    () => import('@/pages/SystemInfo'),
  ];
  loaders.forEach((load) => {
    void load().catch(() => {});
  });
}

function ConsoleContent({ children }: { children: ReactNode }) {
  const { pathname } = useLocation();
  const isTaskCenter = pathname === '/tasks' || pathname.startsWith('/tasks/');
  const isSystemInfo = pathname === '/system-info' || pathname.startsWith('/system-info/');
  const reserveTaskPanel = !isTaskCenter && !isSystemInfo;
  const [taskPanelHeight, setTaskPanelHeight] = useState(36);

  useEffect(() => {
    const win = window as Window & {
      requestIdleCallback?: (cb: () => void, opts?: { timeout: number }) => number;
      cancelIdleCallback?: (id: number) => void;
    };
    if (typeof win.requestIdleCallback === 'function') {
      const id = win.requestIdleCallback(() => prefetchConsoleRoutes(), { timeout: 1500 });
      return () => win.cancelIdleCallback?.(id);
    }
    const timer = window.setTimeout(prefetchConsoleRoutes, 600);
    return () => window.clearTimeout(timer);
  }, []);

  return (
    <div
      className="lqedu-console-content"
      style={{ paddingBottom: reserveTaskPanel ? taskPanelHeight + 4 : 0 }}
    >
      <div key={pathname} className="lqedu-page-stage">
        {children}
      </div>
      {reserveTaskPanel && <TaskPanel onHeightChange={setTaskPanelHeight} />}
    </div>
  );
}

export async function getInitialState(): Promise<InitialState> {
  const token = getToken();
  if (!token) {
    return {};
  }
  try {
    const me = await fetchMe();
    return { name: me.username, roles: me.roles, token };
  } catch {
    clearToken();
    return {};
  }
}

export const layout: RunTimeLayoutConfig = ({ initialState, setInitialState }) => ({
  logo: (
    <span className="lqedu-brand">
      <img className="lqedu-brand-full" src="/logo.svg" alt="FORGE AI LAB" />
      <img className="lqedu-brand-mark" src="/favicon.svg" alt="FORGE AI LAB" />
      <span className="lqedu-brand-version" title={`控制台 v${SYSTEM_INFO.consoleVersion}`}>
        v{SYSTEM_INFO.consoleVersion}
      </span>
    </span>
  ),
  // 侧栏文字由样式隐藏，保留平台标题用于标签页
  title: 'FORGE AI LAB 砺器 · 人工智能实验室',
  pageTitleRender: () => 'FORGE AI LAB 砺器 · 人工智能实验室',
  // 关闭 Umi 布局插件默认的右上角头像/用户名，退出入口统一放在侧边栏底部
  rightContentRender: false,
  breadcrumbRender: false,
  siderWidth: 256,
  menu: { locale: false },
  token: {
    pageContainer: {
      paddingInlinePageContainerContent: 16,
      paddingBlockPageContainerContent: 10,
    },
  },
  // 未登录统一跳转登录页；登录页自身不再拦截
  onPageChange: (location) => {
    const publicPaths = ['/user/login', '/system-info'];
    if (!getToken() && !publicPaths.includes(location?.pathname ?? '')) {
      history.push('/user/login');
    }
  },
  menuFooterRender: () =>
    initialState?.name ? (
      <div className="lqedu-sider-footer">
        <Button
          type="text"
          block
          icon={<LogoutOutlined />}
          className="lqedu-logout"
          title="退出登录"
          onClick={() => {
            Modal.confirm({
              title: '退出登录',
              content: '退出后需要重新登录才能访问控制台，确定退出吗？',
              okText: '退出登录',
              cancelText: '取消',
              okButtonProps: { danger: true },
              centered: true,
              onOk: async () => {
                message.success('已退出登录，正在返回登录页…');
                clearToken();
                await setInitialState({});
                await new Promise((resolve) => setTimeout(resolve, 700));
                history.push('/user/login');
              },
            });
          }}
        >
          退出登录
        </Button>
      </div>
    ) : null,
  childrenRender: (children) => <ConsoleContent>{children}</ConsoleContent>,
});