import { PageContainer, ProCard, ProTable } from '@ant-design/pro-components';
import { Space, Tag, Typography } from 'antd';
import { useEffect, useState } from 'react';
import {
  fetchMiddlewareHealth,
  type MiddlewareComponent,
  type MiddlewareHealth,
} from '@/services/console';

const statusColor = (status: string) =>
  status === 'UP' ? 'green' : status === 'DOWN' ? 'red' : 'orange';

export default function Middleware() {
  const [health, setHealth] = useState<MiddlewareHealth>();

  const load = () => {
    fetchMiddlewareHealth()
      .then(setHealth)
      .catch(() => setHealth(undefined));
  };

  useEffect(() => {
    load();
    const timer = window.setInterval(load, 15000);
    return () => window.clearInterval(timer);
  }, []);

  return (
    <PageContainer title="中间件">
      <ProCard style={{ marginBottom: 16 }}>
        <Space size={16}>
          <span>
            总体状态：
            <Tag color={statusColor(health?.status ?? '')}>{health?.status ?? '未知'}</Tag>
          </span>
          <Typography.Text type="secondary">
            探测时间：{health?.checkedAt ?? '—'}
          </Typography.Text>
        </Space>
      </ProCard>
      <ProTable<MiddlewareComponent>
        rowKey="name"
        search={false}
        options={false}
        pagination={false}
        dataSource={health?.components ?? []}
        columns={[
          { title: '组件', dataIndex: 'name' },
          {
            title: '状态',
            dataIndex: 'status',
            render: (_, row) => <Tag color={statusColor(row.status)}>{row.status}</Tag>,
          },
          { title: '时延(ms)', dataIndex: 'latencyMs' },
          { title: '详情', dataIndex: 'detail', render: (value) => value ?? '—' },
          { title: '错误', dataIndex: 'error', render: (value) => value ?? '—' },
        ]}
      />
    </PageContainer>
  );
}