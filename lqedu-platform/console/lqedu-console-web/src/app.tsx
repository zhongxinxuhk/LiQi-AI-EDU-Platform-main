import { LogoutOutlined } from '@ant-design/icons';
import type { RunTimeLayoutConfig } from '@umijs/max';
import { history } from '@umijs/max';
import { Space } from 'antd';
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
  logo: 'https://gw.alipayobjects.com/zos/rmsportal/KDpgvguMpGfqaHPjicRK.svg',
  menu: { locale: false },
  avatarProps: {
    src: 'https://gw.alipayobjects.com/zos/antfincdn/XAosXuNZyF/BiazfanxmamNRoxxVxka.png',
    title: initialState?.name ?? '未登录',
  },
  // 未登录统一跳转登录页；登录页自身不再拦截
  onPageChange: (location) => {
    if (!getToken() && location?.pathname !== '/user/login') {
      history.push('/user/login');
    }
  },
  rightContentRender: () =>
    initialState?.name ? (
      <Space
        style={{ cursor: 'pointer', color: 'rgba(0,0,0,0.65)' }}
        onClick={async () => {
          clearToken();
          await setInitialState({});
          history.push('/user/login');
        }}
      >
        <LogoutOutlined />
        退出
      </Space>
    ) : null,
  childrenRender: (children) => (
    <div style={{ paddingBottom: 250 }}>
      {children}
      <TaskPanel />
    </div>
  ),
  footerRender: () => null,
});