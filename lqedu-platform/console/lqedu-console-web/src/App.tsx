import { useState } from 'react';
import { Layout, Menu, Typography } from 'antd';
import {
  ApiOutlined, AuditOutlined, CloudServerOutlined, DashboardOutlined,
  DeploymentUnitOutlined, DatabaseOutlined,
} from '@ant-design/icons';
import Overview from './pages/Overview';
import Placeholder from './pages/Placeholder';

const { Header, Sider, Content } = Layout;

const MENU = [
  { key: 'overview', icon: <DashboardOutlined />, label: '概览' },
  { key: 'datasource', icon: <DatabaseOutlined />, label: '数据源' },
  { key: 'middleware', icon: <ApiOutlined />, label: '中间件' },
  { key: 'compute', icon: <CloudServerOutlined />, label: '算力节点' },
  { key: 'tasks', icon: <DeploymentUnitOutlined />, label: '任务中心' },
  { key: 'audit', icon: <AuditOutlined />, label: '审计与密钥' },
];

export default function App() {
  const [active, setActive] = useState('overview');
  const current = MENU.find((m) => m.key === active);

  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Sider theme="dark" width={208}>
        <div style={{ height: 56, display: 'flex', alignItems: 'center', padding: '0 16px', color: '#fff', fontWeight: 600 }}>
          LiQi 系统底座
        </div>
        <Menu theme="dark" mode="inline" selectedKeys={[active]} items={MENU} onClick={(e) => setActive(e.key)} />
      </Sider>
      <Layout>
        <Header style={{ background: '#fff', padding: '0 24px', display: 'flex', alignItems: 'center' }}>
          <Typography.Title level={4} style={{ margin: 0 }}>{current?.label}</Typography.Title>
        </Header>
        <Content style={{ padding: 24 }}>
          {active === 'overview' ? <Overview /> : <Placeholder title={current?.label ?? ''} />}
        </Content>
      </Layout>
    </Layout>
  );
}
