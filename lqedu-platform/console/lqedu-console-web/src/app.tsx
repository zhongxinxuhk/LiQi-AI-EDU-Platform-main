import { LogoutOutlined } from '@ant-design/icons';
import type { RunTimeLayoutConfig } from '@umijs/max';
import { history } from '@umijs/max';
import { Button } from 'antd';
import TaskPanel from '@/components/TaskPanel';
import { clearToken, fetchMe, getToken } from '@/services/auth';

export interface InitialState {
  name?: string;
  roles?: string[];
  token?: string;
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
    if (!getToken() && location?.pathname !== '/user/login') {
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
          onClick={async () => {
            clearToken();
            await setInitialState({});
            history.push('/user/login');
          }}
        >
          退出登录
        </Button>
      </div>
    ) : null,
  childrenRender: (children) => (
    <div style={{ paddingBottom: 250 }}>
      {children}
      <TaskPanel />
    </div>
  ),
  footerRender: () => null,
});