import { LogoutOutlined } from '@ant-design/icons';
import type { RunTimeLayoutConfig } from '@umijs/max';
import { history, useLocation } from '@umijs/max';
import { Button, message, Modal } from 'antd';
import type { ReactNode } from 'react';
import TaskPanel from '@/components/TaskPanel';
import { SYSTEM_INFO } from '@/constants/system';
import { clearToken, fetchMe, getToken } from '@/services/auth';

export interface InitialState {
  name?: string;
  roles?: string[];
  token?: string;
}

function ConsoleContent({ children }: { children: ReactNode }) {
  const { pathname } = useLocation();
  const isTaskCenter = pathname === '/tasks' || pathname.startsWith('/tasks/');
  const isSystemInfo = pathname === '/system-info' || pathname.startsWith('/system-info/');
  const reserveTaskPanel = !isTaskCenter && !isSystemInfo;
  return (
    <div className="lqedu-console-content" style={{ paddingBottom: reserveTaskPanel ? 250 : 0 }}>
      {children}
      {reserveTaskPanel && <TaskPanel />}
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
  // 标识图已包含 FORGE AI LAB 字样，侧栏文字由样式隐藏，保留平台标题用于标签页
  title: '下一代资源管理与服务调度平台',
  pageTitleRender: () => '下一代资源管理与服务调度平台',
  // 关闭 Umi 布局插件默认的右上角头像/用户名，退出入口统一放在侧边栏底部
  rightContentRender: false,
  siderWidth: 256,
  menu: { locale: false },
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