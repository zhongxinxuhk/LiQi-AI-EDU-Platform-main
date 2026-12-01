import {
  PageContainer,
  ProCard,
  ProTable,
  StatisticCard,
} from '@ant-design/pro-components';
import { Alert, Space, Tag, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { fetchHealth, fetchPing, type HealthResponse, type PingResponse } from '@/services/console';

const { Statistic } = StatisticCard;

const statusColor = (s: string) => (s === 'UP' ? 'green' : s === 'DOWN' ? 'red' : 'orange');

export default function Welcome() {
  const [ping, setPing] = useState<PingResponse>();
  const [health, setHealth] = useState<HealthResponse>();
  const [error, setError] = useState<string>();

  const load = async () => {
    try {
      const [p, h] = await Promise.all([fetchPing(), fetchHealth()]);
      setPing(p);
      setHealth(h);
      setError(undefined);
    } catch (e) {
      setError((e as Error).message);
    }
  };

  useEffect(() => {
    load();
    const timer = window.setInterval(load, 15000);
    return () => window.clearInterval(timer);
  }, []);

  const components = Object.entries(health?.components ?? {}).map(([name, c]) => ({
    name,
    status: c.status,
  }));

  return (
    <PageContainer title={false} ghost>
      <ProCard
        style={{ marginBottom: 16 }}
        bodyStyle={{ padding: 24 }}
      >
        <Space direction="vertical" size={4}>
          <Typography.Title level={3} style={{ margin: 0 }}>
            欢迎回来，平台管理员
          </Typography.Title>
          <Typography.Text type="secondary">
            LiQi 系统底座 · 只存配置与任务，不在教学数据面（TD ACR-24）
          </Typography.Text>
        </Space>
      </ProCard>

      {error && (
        <Alert
          style={{ marginBottom: 16 }}
          type="error"
          showIcon
          message="底座不可达"
          description={error}
        />
      )}

      <ProCard gutter={16} ghost style={{ marginBottom: 16 }}>
        <StatisticCard
          colSpan={6}
          statistic={{ title: '底座服务', value: ping?.service ?? '-', valueStyle: { fontSize: 18 } }}
        />
        <StatisticCard colSpan={6} statistic={{ title: '系统库表数', value: ping?.tables ?? 0, suffix: '张' }} />
        <StatisticCard colSpan={6} statistic={{ title: 'Schema 版本', value: ping?.schema ?? '-' }} />
        <StatisticCard
          colSpan={6}
          statistic={{
            title: '健康状态',
            value: health?.status ?? '未知',
            valueStyle: { color: health?.status === 'UP' ? '#3f8600' : '#cf1322' },
          }}
        />
      </ProCard>

      <ProCard title="组件健康" style={{ marginBottom: 16 }}>
        <ProTable
          rowKey="name"
          search={false}
          pagination={false}
          options={false}
          dataSource={components}
          columns={[
            { title: '组件', dataIndex: 'name' },
            {
              title: '状态',
              dataIndex: 'status',
              render: (_, record) => <Tag color={statusColor(record.status)}>{record.status}</Tag>,
            },
          ]}
        />
      </ProCard>

      <ProCard title="运行信息">
        <Statistic
          title="存储"
          value="SQLite（config/tasks only）"
          valueStyle={{ fontSize: 14 }}
        />
      </ProCard>
    </PageContainer>
  );
}
