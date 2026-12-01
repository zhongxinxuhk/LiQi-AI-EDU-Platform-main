import { useEffect, useState } from 'react';
import { Alert, Card, Col, Descriptions, Row, Space, Statistic, Table, Tag, Typography } from 'antd';
import { fetchHealth, fetchPing, type HealthResponse, type PingResponse } from '../api';

const statusColor = (s: string) => (s === 'UP' ? 'green' : s === 'DOWN' ? 'red' : 'orange');

export default function Overview() {
  const [ping, setPing] = useState<PingResponse>();
  const [health, setHealth] = useState<HealthResponse>();
  const [error, setError] = useState<string>();

  const load = () => {
    Promise.all([fetchPing(), fetchHealth()])
      .then(([p, h]) => { setPing(p); setHealth(h); setError(undefined); })
      .catch((e: Error) => setError(e.message));
  };

  useEffect(() => {
    load();
    const timer = window.setInterval(load, 15000);
    return () => window.clearInterval(timer);
  }, []);

  const components = Object.entries(health?.components ?? {}).map(([name, c]) => ({
    key: name,
    name,
    status: c.status,
  }));

  return (
    <Space direction="vertical" size={16} style={{ width: '100%' }}>
      {error && <Alert type="error" showIcon message="底座不可达" description={error} />}
      <Row gutter={16}>
        <Col span={6}><Card><Statistic title="底座服务" value={ping?.service ?? '-'} /></Card></Col>
        <Col span={6}><Card><Statistic title="系统库表数" value={ping?.tables ?? 0} suffix="张" /></Card></Col>
        <Col span={6}><Card><Statistic title="Schema 版本" value={ping?.schema ?? '-'} /></Card></Col>
        <Col span={6}><Card><Statistic title="健康状态" value={health?.status ?? '未知'} valueStyle={{ color: health?.status === 'UP' ? '#3f8600' : '#cf1322' }} /></Card></Col>
      </Row>
      <Card title="运行信息" extra={<Typography.Link onClick={load}>刷新</Typography.Link>}>
        <Descriptions column={2} size="small">
          <Descriptions.Item label="存储">SQLite（仅配置与任务，ACR-24 不在数据面）</Descriptions.Item>
          <Descriptions.Item label="版本">{ping?.version ?? '-'}</Descriptions.Item>
        </Descriptions>
      </Card>
      <Card title="组件健康">
        <Table
          size="small"
          pagination={false}
          dataSource={components}
          columns={[
            { title: '组件', dataIndex: 'name' },
            { title: '状态', dataIndex: 'status', render: (s: string) => <Tag color={statusColor(s)}>{s}</Tag> },
          ]}
        />
      </Card>
    </Space>
  );
}
