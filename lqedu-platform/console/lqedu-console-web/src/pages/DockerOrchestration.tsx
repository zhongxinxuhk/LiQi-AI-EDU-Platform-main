import {
  FileTextOutlined,
  PlayCircleOutlined,
  PoweroffOutlined,
  ReloadOutlined,
  SyncOutlined,
} from '@ant-design/icons';
import { PageContainer } from '@ant-design/pro-components';
import {
  Alert,
  Badge,
  Button,
  Card,
  Col,
  Drawer,
  Popconfirm,
  Row,
  Space,
  Statistic,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  fetchDockerContainerLogs,
  fetchDockerOverview,
  restartDockerContainer,
  startDockerContainer,
  stopDockerContainer,
  type DockerContainerRow,
  type DockerOverviewResponse,
  type DockerServiceGroup,
} from '@/services/docker';

export default function DockerOrchestration() {
  const [data, setData] = useState<DockerOverviewResponse>();
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<string>();
  const [logOpen, setLogOpen] = useState(false);
  const [logLoading, setLogLoading] = useState(false);
  const [logTitle, setLogTitle] = useState('');
  const [logContent, setLogContent] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setData(await fetchDockerOverview());
    } catch (err) {
      message.error((err as Error).message || '读取 Docker 集群状态失败');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const act = async (row: DockerContainerRow, op: 'start' | 'stop' | 'restart') => {
    setBusyId(row.id);
    try {
      if (op === 'start') await startDockerContainer(row.id);
      if (op === 'stop') await stopDockerContainer(row.id);
      if (op === 'restart') await restartDockerContainer(row.id);
      message.success(`容器 ${row.name} 已执行 ${op}`);
      await load();
    } catch (err) {
      message.error((err as Error).message || '容器操作失败');
    } finally {
      setBusyId(undefined);
    }
  };

  const openLogs = async (row: DockerContainerRow) => {
    setLogTitle(`${row.name} (${row.service})`);
    setLogOpen(true);
    setLogLoading(true);
    setLogContent('');
    try {
      const resp = await fetchDockerContainerLogs(row.id, 150);
      setLogContent(resp.logs || '（暂无输出日志）');
    } catch (err) {
      setLogContent(`拉取日志失败：${(err as Error).message}`);
    } finally {
      setLogLoading(false);
    }
  };

  const memGb = data?.hostMemoryBytes
    ? (data.hostMemoryBytes / (1024 * 1024 * 1024)).toFixed(1)
    : '-';

  return (
    <PageContainer
      header={{
        title: '容器编排',
        subTitle: data ? `受管项目 ${data.composeProject} · ${data.endpoint}` : 'Docker 集群与负载均衡控制',
        extra: [
          <Button key="refresh" icon={<ReloadOutlined />} loading={loading} onClick={() => void load()}>
            刷新集群
          </Button>,
        ],
      }}
    >
      {!loading && data && !data.connected && (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          message="宿主机 Docker Engine 未连接"
          description={
            data.message ||
            '请通过 deploy/docker-compose.ha.yml 启动并确保仅基座 console-api 挂载 /var/run/docker.sock。'
          }
        />
      )}

      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        <Col xs={12} sm={6}>
          <Card size="small">
            <Statistic
              title="Docker Engine"
              value={data?.connected ? `v${data.engineVersion}` : '未连接'}
              valueStyle={{ fontSize: 18, color: data?.connected ? '#1677ff' : '#999' }}
            />
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card size="small">
            <Statistic
              title="运行中 / 受管容器"
              value={`${data?.runningContainerCount ?? 0} / ${data?.managedContainerCount ?? 0}`}
              valueStyle={{ fontSize: 18 }}
            />
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card size="small">
            <Statistic
              title="负载均衡服务簇"
              value={data?.loadBalancedServiceCount ?? 0}
              suffix={`/ ${data?.serviceCount ?? 0}`}
              valueStyle={{ fontSize: 18, color: '#52c41a' }}
            />
          </Card>
        </Col>
        <Col xs={12} sm={6}>
          <Card size="small">
            <Statistic
              title="宿主机资源"
              value={`${data?.hostCpus ?? 0}C / ${memGb}G`}
              valueStyle={{ fontSize: 18 }}
            />
          </Card>
        </Col>
      </Row>

      {(data?.networks?.length ?? 0) > 0 && (
        <Card size="small" title="Docker 隔离网络拓扑" style={{ marginBottom: 16 }}>
          <Space wrap>
            {data?.networks.map((n) => (
              <Tag key={n.name} color={n.internal ? 'blue' : 'gold'}>
                {n.name} · {n.internal ? '纯内网隔离' : '边缘/出向桥'} · {n.containerCount} 容器
              </Tag>
            ))}
          </Space>
        </Card>
      )}

      <Card size="small" title="微服务负载均衡副本矩阵" style={{ marginBottom: 16 }}>
        <Table<DockerServiceGroup>
          rowKey="service"
          size="small"
          loading={loading}
          pagination={false}
          dataSource={data?.services ?? []}
          columns={[
            { title: '服务名', dataIndex: 'service', render: (v: string) => <Typography.Text strong>{v}</Typography.Text> },
            { title: '层级', dataIndex: 'tier', render: (v: string) => <Tag>{v}</Tag> },
            {
              title: '在线副本',
              render: (_: unknown, r: DockerServiceGroup) => (
                <Space size={6}>
                  <Badge status={r.runningReplicas === r.totalReplicas && r.totalReplicas > 0 ? 'success' : 'warning'} />
                  <span>
                    {r.runningReplicas} / {r.totalReplicas}
                  </span>
                </Space>
              ),
            },
            {
              title: '负载均衡',
              dataIndex: 'loadBalanced',
              render: (lb: boolean) => (lb ? <Tag color="green">多副本 LB</Tag> : <Tag>单实例</Tag>),
            },
            {
              title: '所属网络',
              dataIndex: 'networks',
              render: (nets: string[]) => (
                <Space size={4} wrap>
                  {(nets || []).map((n) => (
                    <Tag key={n} bordered={false}>
                      {n}
                    </Tag>
                  ))}
                </Space>
              ),
            },
          ]}
        />
      </Card>

      <Card size="small" title="受管容器实例控制（仅基座持有 Docker 操控权）">
        <Table<DockerContainerRow>
          rowKey="id"
          size="small"
          loading={loading}
          pagination={{ pageSize: 15 }}
          dataSource={data?.containers ?? []}
          columns={[
            {
              title: '容器名称',
              dataIndex: 'name',
              render: (v: string, r: DockerContainerRow) => (
                <Space direction="vertical" size={0}>
                  <Typography.Text strong>{v}</Typography.Text>
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    {r.shortId} · {r.image}
                  </Typography.Text>
                </Space>
              ),
            },
            { title: '所属服务', dataIndex: 'service', render: (v: string) => <Tag color="geekblue">{v}</Tag> },
            {
              title: '状态',
              dataIndex: 'state',
              render: (st: string, r: DockerContainerRow) => (
                <Space direction="vertical" size={0}>
                  <Tag color={st === 'running' ? 'success' : st === 'exited' ? 'default' : 'error'}>{st}</Tag>
                  <Typography.Text type="secondary" style={{ fontSize: 11 }}>
                    {r.status}
                  </Typography.Text>
                </Space>
              ),
            },
            {
              title: '对外端口',
              dataIndex: 'publishedPorts',
              render: (ports: string[]) =>
                ports?.length ? (
                  <Space size={4} wrap>
                    {ports.map((p) => (
                      <Tag key={p} color="orange">
                        {p}
                      </Tag>
                    ))}
                  </Space>
                ) : (
                  <Tag color="blue">纯内网（零暴露）</Tag>
                ),
            },
            {
              title: '操作',
              width: 240,
              render: (_: unknown, r: DockerContainerRow) => (
                <Space size={4}>
                  {r.state !== 'running' ? (
                    <Button
                      size="small"
                      type="link"
                      icon={<PlayCircleOutlined />}
                      loading={busyId === r.id}
                      onClick={() => void act(r, 'start')}
                    >
                      启动
                    </Button>
                  ) : (
                    <Popconfirm
                      title={`确认停止容器 ${r.name}？`}
                      disabled={r.service === 'console-api'}
                      onConfirm={() => void act(r, 'stop')}
                    >
                      <Button
                        size="small"
                        type="link"
                        danger
                        icon={<PoweroffOutlined />}
                        disabled={r.service === 'console-api'}
                        loading={busyId === r.id}
                      >
                        停止
                      </Button>
                    </Popconfirm>
                  )}
                  <Button
                    size="small"
                    type="link"
                    icon={<SyncOutlined />}
                    loading={busyId === r.id}
                    onClick={() => void act(r, 'restart')}
                  >
                    重启
                  </Button>
                  <Button size="small" type="link" icon={<FileTextOutlined />} onClick={() => void openLogs(r)}>
                    日志
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      </Card>

      <Drawer
        title={`容器日志 · ${logTitle}`}
        width={760}
        open={logOpen}
        onClose={() => setLogOpen(false)}
      >
        <pre
          style={{
            margin: 0,
            padding: 12,
            background: '#111827',
            color: '#e5e7eb',
            borderRadius: 8,
            fontSize: 12,
            lineHeight: 1.5,
            maxHeight: '78vh',
            overflow: 'auto',
            whiteSpace: 'pre-wrap',
            wordBreak: 'break-all',
          }}
        >
          {logLoading ? '正在拉取最新 150 行日志...' : logContent}
        </pre>
      </Drawer>
    </PageContainer>
  );
}
