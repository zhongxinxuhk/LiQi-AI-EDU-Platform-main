import { PageContainer, ProCard, ProTable, type ProColumns } from '@ant-design/pro-components';
import { Alert, Progress, Space, Statistic, Tag, Typography } from 'antd';
import { useCallback, useEffect, useState } from 'react';
import { formatLocalTime } from '@/utils/time';
import { fetchHealth, fetchPing, type HealthResponse, type PingResponse } from '@/services/console';
import {
  listDatasources,
  listMiddleware,
  listServices,
  listTasks,
  type DatasourceRow,
  type MiddlewareRow,
  type ServiceRow,
  type TaskRow,
} from '@/services/platform';

const taskState: Record<string, { color: string; text: string }> = {
  QUEUED: { color: 'default', text: '排队中' },
  RUNNING: { color: 'processing', text: '执行中' },
  PAUSED: { color: 'warning', text: '已暂停' },
  SUCCEEDED: { color: 'success', text: '成功' },
  FAILED: { color: 'error', text: '失败' },
  CANCELED: { color: 'default', text: '已取消' },
};

const componentNames: Record<string, string> = {
  db: '数据库',
  diskSpace: '磁盘空间',
  livenessState: '存活探针',
  readinessState: '就绪探针',
  ping: 'Ping',
  ssl: 'SSL',
};

const statusColor = (status: string) =>
  status === 'UP' ? 'green' : status === 'DOWN' ? 'red' : 'orange';

export default function Welcome() {
  const [ping, setPing] = useState<PingResponse>();
  const [health, setHealth] = useState<HealthResponse>();
  const [services, setServices] = useState<ServiceRow[]>([]);
  const [infra, setInfra] = useState<MiddlewareRow[]>([]);
  const [datasources, setDatasources] = useState<DatasourceRow[]>([]);
  const [tasks, setTasks] = useState<TaskRow[]>([]);
  const [error, setError] = useState<string>();

  const load = useCallback(async () => {
    try {
      const [p, h, serviceRows, infraRows, dbRows, latestTasks] = await Promise.all([
        fetchPing(),
        fetchHealth(),
        listServices(),
        listMiddleware(),
        listDatasources(),
        listTasks(5),
      ]);
      setPing(p);
      setHealth(h);
      setServices(serviceRows);
      setInfra(infraRows);
      setDatasources(dbRows);
      setTasks(latestTasks);
      setError(undefined);
    } catch (exception) {
      setError((exception as Error).message);
    }
  }, []);

  useEffect(() => {
    load();
    const timer = window.setInterval(load, 10000);
    return () => window.clearInterval(timer);
  }, [load]);

  const middleware = infra.filter((row) => ['REDIS', 'RABBITMQ'].includes(row.kind));
  const compute = infra.filter((row) => ['OPENSTACK', 'PVE'].includes(row.kind));

  const serviceUp = services.filter((row) => row.state === 'UP').length;
  const serviceMissing = services.filter((row) => !row.configured).length;
  const middlewareUp = middleware.filter((row) => row.state === 'UP').length;
  const dbActive = datasources.filter((row) => row.state === 'ACTIVE').length;
  const dbTested = datasources.filter((row) => row.last_test_ok === 1).length;
  const computeUp = compute.filter((row) => row.state === 'UP').length;

  const components = Object.entries(health?.components ?? {}).map(([name, component]) => ({
    name,
    label: componentNames[name] ?? name,
    status: component.status,
  }));
  const componentsUp = components.filter((component) => component.status === 'UP').length;

  const taskColumns: ProColumns<TaskRow>[] = [
    {
      title: '任务',
      dataIndex: 'title',
      ellipsis: true,
      render: (_, row) => row.title || row.type,
    },
    {
      title: '状态',
      dataIndex: 'state',
      width: 100,
      render: (_, row) => {
        const meta = taskState[row.state] ?? { color: 'default', text: row.state };
        return <Tag color={meta.color}>{meta.text}</Tag>;
      },
    },
    {
      title: '进度',
      width: 170,
      render: (_, row) => {
        const percent = row.progress_total
          ? Math.min(100, Math.round((row.progress_current / row.progress_total) * 100))
          : row.state === 'SUCCEEDED'
            ? 100
            : 0;
        return (
          <Space size={8}>
            <Progress percent={percent} size="small" showInfo={false} style={{ width: 90 }} />
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {row.progress_current}/{row.progress_total || '—'}
            </Typography.Text>
          </Space>
        );
      },
    },
    { title: '开始时间', dataIndex: 'created_at', width: 170, render: (value) => formatLocalTime(value as string) },
  ];

  return (
    <PageContainer
      className="lqedu-welcome-page"
      title="平台概览"
      subTitle="下一代资源管理与服务调度平台 · 配置与任务不进入教学数据面（TD ACR-24）"
    >
      {error && (
        <Alert
          style={{ marginBottom: 16 }}
          type="error"
          showIcon
          message="底座数据暂不可达"
          description={error}
        />
      )}

      <ProCard gutter={16} ghost style={{ marginBottom: 16 }}>
        <ProCard colSpan={6} bordered bodyStyle={{ padding: 16 }}>
          <Statistic title="服务项" value={serviceUp} suffix={`/ ${services.length}`} />
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            缺失 {serviceMissing} · 离线 {services.filter((row) => row.state === 'DOWN').length}
          </Typography.Text>
        </ProCard>
        <ProCard colSpan={6} bordered bodyStyle={{ padding: 16 }}>
          <Statistic
            title="中间件"
            value={middleware.length ? middlewareUp : '—'}
            suffix={middleware.length ? `/ ${middleware.length}` : undefined}
          />
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            {middleware.length ? 'Redis / RabbitMQ 接入' : '尚未添加中间件'}
          </Typography.Text>
        </ProCard>
        <ProCard colSpan={6} bordered bodyStyle={{ padding: 16 }}>
          <Statistic
            title="数据库"
            value={datasources.length ? dbActive : '—'}
            suffix={datasources.length ? `/ ${datasources.length}` : undefined}
          />
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            {datasources.length ? `最近测试通过 ${dbTested}` : '尚未添加数据源'}
          </Typography.Text>
        </ProCard>
        <ProCard colSpan={6} bordered bodyStyle={{ padding: 16 }}>
          <Statistic
            title="算力节点"
            value={compute.length ? computeUp : '—'}
            suffix={compute.length ? `/ ${compute.length}` : undefined}
          />
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            {compute.length ? 'OpenStack / PVE 接入' : '尚未添加算力资源'}
          </Typography.Text>
        </ProCard>
      </ProCard>

      <ProCard
        title="组件健康"
        extra={
          <Typography.Text type="secondary">
            {componentsUp}/{components.length || '—'} 正常
          </Typography.Text>
        }
        style={{ marginBottom: 16 }}
        bodyStyle={{ padding: '12px 20px' }}
      >
        <div className="lqedu-health-chips">
          {components.map((component) => (
            <div className="lqedu-health-chip" key={component.name}>
              <span>{component.label}</span>
              <Tag color={statusColor(component.status)}>{component.status}</Tag>
            </div>
          ))}
          {!components.length && <Typography.Text type="secondary">暂无组件状态</Typography.Text>}
        </div>
      </ProCard>

      <ProCard
        title="最新任务"
        extra={<a onClick={load}>刷新</a>}
        style={{ marginBottom: 16 }}
        bodyStyle={{ padding: '0 8px 4px' }}
      >
        <ProTable<TaskRow>
          rowKey="id"
          search={false}
          pagination={false}
          options={false}
          size="small"
          dataSource={tasks}
          columns={taskColumns}
          locale={{ emptyText: '暂无任务' }}
        />
      </ProCard>

      <ProCard title="运行信息">
        <Space size={32} wrap>
          <Statistic title="底座服务" value={ping?.service ?? '-'} valueStyle={{ fontSize: 16 }} />
          <Statistic title="系统库表数" value={ping?.tables ?? 0} suffix="张" valueStyle={{ fontSize: 16 }} />
          <Statistic title="Schema 版本" value={ping?.schema ?? '-'} valueStyle={{ fontSize: 16 }} />
          <Statistic
            title="健康状态"
            value={health?.status ?? '未知'}
            valueStyle={{ fontSize: 16, color: health?.status === 'UP' ? '#389e0d' : '#cf1322' }}
          />
        </Space>
      </ProCard>
    </PageContainer>
  );
}