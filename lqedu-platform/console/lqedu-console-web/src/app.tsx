import type { RunTimeLayoutConfig } from '@umijs/max';

export async function getInitialState(): Promise<{ name: string }> {
  return { name: '平台管理员' };
}

export const layout: RunTimeLayoutConfig = ({ initialState }) => ({
  logo: 'https://gw.alipayobjects.com/zos/rmsportal/KDpgvguMpGfqaHPjicRK.svg',
  menu: { locale: false },
  avatarProps: {
    src: 'https://gw.alipayobjects.com/zos/antfincdn/XAosXuNZyF/BiazfanxmamNRoxxVxka.png',
    title: initialState?.name,
  },
  footerRender: () => null,
});
