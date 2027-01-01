import {
  BugOutlined,
  DeleteOutlined,
  DownloadOutlined,
  FileTextOutlined,
  PlayCircleOutlined,
  PoweroffOutlined,
  ReloadOutlined,
  RetweetOutlined,
  SettingOutlined,
  SyncOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { PageContainer } from '@ant-design/pro-components';
import {
  Alert,
  Badge,
  Button,
  Card,
  Col,
  Descriptions,
  Drawer,
  InputNumber,
  Modal,
  Popconfirm,
  Row,
  Select,
  Space,
  Statistic,
  Switch,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  deleteDockerContainer,
  downloadDockerContainerLogs,
  fetchDockerContainerDiagnostics,
  fetchDockerContainerLogs,
  fetchDockerOverview,
  reconcileDockerFailover,
  replaceDockerContainer,
  restartDockerContainer,
  scaleDockerService,
  startDockerContainer,
  stopDockerContainer,
  type DockerContainerDiagnostics,
  type DockerContainerRow,
  type DockerOverviewResponse,
  type DockerServiceGroup,
} from '@/services/docker';

export default function DockerOrchestration() {
  const [data, setData] = useState<DockerOverviewResponse>();
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<string>();
  const [reconciling, setReconciling] = useState(false);

  // Scale & LB policy modal
  const [scaleTarget, setScaleTarget] = useState<DockerServiceGroup>();
  const [scaleReplicas, setScaleReplicas] = useState(2);
  const [scaleFailover, setScaleFailover] = useState(true);
  const [scaleStrategy, setScaleStrategy] = useState('ROUND_ROBIN');
  const [scaling, setScaling] = useState(false);

  // Logs drawer
  const [logOpen, setLogOpen] = useState(false);
  const [logLoading, setLogLoading] = useState(false);
  const [logTarget, setLogTarget] = useState<DockerContainerRow>();
  const [logTitle, setLogTitle] = useState('');
  const [logContent, setLogContent] = useState('');

  // Diagnostics modal (OOM / ExitCode)
  const [diagOpen, setDiagOpen] = useState(false);
  const [diagLoading, setDiagLoading] = useState(false);
  const [diagData, setDiagData] = useState<DockerContainerDiagnostics>();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setData(await fetchDockerOverview());
    } catch (err) {
      message.error((err as Error).message || '读取宿主机 Docker 集群状态失败');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const openScaleModal = (svc: DockerServiceGroup) => {
    setScaleTarget(svc);
    setScaleReplicas(svc.desiredReplicas || Math.max(1, svc.runningReplicas));
    setScaleFailover(svc.autoFailover ?? true);
    setScaleStrategy(svc.lbStrategy || 'ROUND_ROBIN');
  };

  const submitScale = async () => {
    if (!scaleTarget) return;
    setScaling(true);
    try {
      const res = await scaleDockerService(scaleTarget.service, {
        desiredReplicas: scaleReplicas,
        autoFailover: scaleFailover,
        lbStrategy: scaleStrategy,
      });
      message.success(
        `已落库并应用：期望 ${res.policy.desiredReplicas} 副本（新增 ${res.createdContainers.length}，停机保留 ${res.stoppedRetainedContainers.length}）`,
      );
      setScaleTarget(undefined);
      await load();
    } catch (err) {
      message.error((err as Error).message || '扩缩容操作失败');
    } finally {
      setScaling(false);
    }
  };

  const runReconcile = async () => {
    setReconciling(true);
    try {
      const res = await reconcileDockerFailover();
      message.success(
        res.recoveredCount > 0
          ? `自动顶替完成：已为 ${res.recoveredCount} 个服务补齐新副本，旧停止容器已保留待处理`
          : '巡检完成：所有受管服务副本均满足数据库期望值',
      );
      await load();
    } catch (err) {
      message.error((err as Error).message || '巡检失败');
    } finally {
      setReconciling(false);
    }
  };

  const act = async (
    row: DockerContainerRow,
    op: 'start' | 'stop' | 'restart' | 'replace' | 'delete',
  ) => {
    setBusyId(row.id);
    try {
      if (op === 'start') await startDockerContainer(row.id);
      if (op === 'stop') await stopDockerContainer(row.id);
      if (op === 'restart') await restartDockerContainer(row.id);
      if (op === 'replace') {
        const res = await replaceDockerContainer(row.id, '基座人工触发零停机替换');
        message.success(`新副本已启动顶替，旧容器已断网保留为 ${res.retainedOldContainer}`);
        await load();
        return;
      }
      if (op === 'delete') {
        await deleteDockerContainer(row.id);
        message.success(`已彻底删除保留容器 ${row.name}`);
        await load();
        return;
      }
      message.success(`容器 ${row.name} 已执行 ${op}`);
      await load();
    } catch (err) {
      message.error((err as Error).message || '容器操作失败');
    } finally {
      setBusyId(undefined);
    }
  };

  const openLogs = async (row: DockerContainerRow) => {
    setLogTarget(row);
    setLogTitle(`${row.name} (${row.service})`);
    setLogOpen(true);
    setLogLoading(true);
    setLogContent('');
    try {
      const resp = await fetchDockerContainerLogs(row.id, 200);
      setLogContent(resp.logs || '（暂无输出日志）');
    } catch (err) {
      setLogContent(`拉取日志失败：${(err as Error).message}`);
    } finally {
      setLogLoading(false);
    }
  };

  const openDiagnostics = async (row: DockerContainerRow) => {
    setDiagOpen(true);
    setDiagLoading(true);
    setDiagData(undefined);
    try {
      setDiagData(await fetchDockerContainerDiagnostics(row.id));
    } catch (err) {
      message.error((err as Error).message || '读取容器诊断信息失败');
    } finally {
      setDiagLoading(false);
    }
  };

  const handleDownloadLogs = async (row: DockerContainerRow) => {
    try {
      await downloadDockerContainerLogs(row.id, row.name, 500);
      message.success(`已导出 ${row.name}.log`);
    } catch (err) {
      message.error((err as Error).message || '导出日志失败');
    }
  };

  const memGb = data?.hostMemoryBytes
    ? (data.hostMemoryBytes / (1024 * 1024 * 1024)).toFixed(1)
    : '-';

  return (
    <PageContainer
      header={{
        title: '容器编排',
        subTitle: data
          ? `宿主机直控 · 项目 ${data.composeProject} · ${data.endpoint}`
          : '同宿主机 Docker 集群与负载均衡控制',
        extra: [
          <Button
            key="reconcile"
            icon={<ThunderboltOutlined />}
            loading={reconciling}
            onClick={() => void runReconcile()}
          >
            立即故障顶替巡检
          </Button>,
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
            '请确保基座进程对同宿主机 /var/run/docker.sock 有读写权限，并使用 deploy/docker-compose.host-console.yml 启动业务容器栈。'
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
              title="运行中 / 待清理保留"
              value={`${data?.runningContainerCount ?? 0} / ${data?.retainedStoppedCount ?? 0}`}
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
              title="宿主机算力"
              value={`${data?.hostCpus ?? 0}C / ${memGb}G`}
              valueStyle={{ fontSize: 18 }}
            />
          </Card>
        </Col>
      </Row>

      {data?.hostCompatibility && (
        <Card size="small" style={{ marginBottom: 14 }}>
          <Space wrap size={[8, 6]}>
            <Tag color={data.hostCompatibility.supported ? 'green' : 'default'}>
              宿主机：{data.hostCompatibility.osName} ({data.hostCompatibility.arch})
            </Tag>
            <Tag color="blue">
              引擎：{data.hostCompatibility.containerRuntime} · API v
              {data.hostCompatibility.negotiatedApiVersion || 'auto'}
            </Tag>
            <Tag>{data.hostCompatibility.cgroupVersion}</Tag>
            <Tag color={data.hostCompatibility.selinuxMode === 'enforcing' ? 'orange' : 'default'}>
              SELinux：{data.hostCompatibility.selinuxMode}
            </Tag>
            {data.hostCompatibility.kysecStatus !== 'not-present' && (
              <Tag
                color={
                  data.hostCompatibility.kysecStatus === 'normal' ||
                  data.hostCompatibility.kysecStatus === 'enforcing'
                    ? 'orange'
                    : 'green'
                }
              >
                麒麟 KYSEC：{data.hostCompatibility.kysecStatus}
              </Tag>
            )}
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              认证系统：{data.hostCompatibility.supportedDistros.join(' / ')}
            </Typography.Text>
          </Space>
          {(data.hostCompatibility.warnings?.length ?? 0) > 0 && (
            <Alert
              type="warning"
              showIcon
              style={{ marginTop: 10 }}
              message={data.hostCompatibility.warnings.join(' ')}
              description={data.hostCompatibility.recommendations?.join(' ')}
            />
          )}
        </Card>
      )}

      {(data?.networks?.length ?? 0) > 0 && (
        <Card size="small" title="Docker 隔离网络拓扑" style={{ marginBottom: 16 }}>
          <Space wrap>
            {data?.networks.map((n) => (
              <Tag key={n.name} color={n.internal ? 'blue' : 'gold'}>
                {n.name} · {n.internal ? '纯内网隔离' : '边缘/宿主机桥'} · {n.containerCount} 容器
              </Tag>
            ))}
          </Space>
        </Card>
      )}

      <Card size="small" title="微服务负载均衡与自动顶替策略（持久化于基座数据库）" style={{ marginBottom: 16 }}>
        <Table<DockerServiceGroup>
          rowKey="service"
          size="small"
          loading={loading}
          pagination={false}
          dataSource={data?.services ?? []}
          columns={[
            {
              title: '服务名',
              dataIndex: 'service',
              render: (v: string) => <Typography.Text strong>{v}</Typography.Text>,
            },
            { title: '层级', dataIndex: 'tier', render: (v: string) => <Tag>{v}</Tag> },
            {
              title: '运行 / 期望副本',
              render: (_: unknown, r: DockerServiceGroup) => (
                <Space size={6}>
                  <Badge
                    status={r.runningReplicas >= r.desiredReplicas && r.runningReplicas > 0 ? 'success' : 'warning'}
                  />
                  <span>
                    {r.runningReplicas} / {r.desiredReplicas}
                  </span>
                  {r.retainedStoppedReplicas > 0 && (
                    <Tag color="orange">{r.retainedStoppedReplicas} 已停止保留</Tag>
                  )}
                </Space>
              ),
            },
            {
              title: '负载均衡',
              render: (_: unknown, r: DockerServiceGroup) => (
                <Space size={4}>
                  {r.loadBalanced ? <Tag color="green">多副本 LB</Tag> : <Tag>单实例</Tag>}
                  <Tag bordered={false}>{r.lbStrategy || 'ROUND_ROBIN'}</Tag>
                </Space>
              ),
            },
            {
              title: '故障秒级顶替',
              dataIndex: 'autoFailover',
              render: (on: boolean) => (on ? <Tag color="cyan">已开启</Tag> : <Tag>已关闭</Tag>),
            },
            {
              title: '操作',
              width: 140,
              render: (_: unknown, r: DockerServiceGroup) => (
                <Button
                  size="small"
                  type="link"
                  icon={<SettingOutlined />}
                  disabled={r.service === 'console-api' || r.service === 'edge-lb'}
                  onClick={() => openScaleModal(r)}
                >
                  扩缩容 / LB
                </Button>
              ),
            },
          ]}
        />
      </Card>

      <Card size="small" title="受管容器实例（停止容器默认断网保留，供人工提取日志或手动删除）">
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
                  <Space size={6}>
                    <Typography.Text strong>{v}</Typography.Text>
                    {r.retained && r.state !== 'running' && <Tag color="orange">已停止保留</Tag>}
                  </Space>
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
                  <Tag color={st === 'running' ? 'success' : st === 'exited' ? 'warning' : 'error'}>{st}</Tag>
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
              width: 310,
              render: (_: unknown, r: DockerContainerRow) => (
                <Space size={2} wrap>
                  {r.state !== 'running' ? (
                    <>
                      <Button
                        size="small"
                        type="link"
                        icon={<PlayCircleOutlined />}
                        loading={busyId === r.id}
                        onClick={() => void act(r, 'start')}
                      >
                        启动
                      </Button>
                      <Popconfirm
                        title={`确认彻底删除已停止的保留容器 ${r.name}？`}
                        onConfirm={() => void act(r, 'delete')}
                      >
                        <Button
                          size="small"
                          type="link"
                          danger
                          icon={<DeleteOutlined />}
                          loading={busyId === r.id}
                        >
                          删除
                        </Button>
                      </Popconfirm>
                    </>
                  ) : (
                    <>
                      <Popconfirm
                        title={`确认零停机替换 ${r.name}？（先拉起新副本顶替，旧容器断网停止保留）`}
                        disabled={r.service === 'console-api'}
                        onConfirm={() => void act(r, 'replace')}
                      >
                        <Button
                          size="small"
                          type="link"
                          icon={<RetweetOutlined />}
                          disabled={r.service === 'console-api'}
                          loading={busyId === r.id}
                        >
                          替换
                        </Button>
                      </Popconfirm>
                      <Button
                        size="small"
                        type="link"
                        icon={<SyncOutlined />}
                        loading={busyId === r.id}
                        onClick={() => void act(r, 'restart')}
                      >
                        重启
                      </Button>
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
                    </>
                  )}
                  <Button size="small" type="link" icon={<BugOutlined />} onClick={() => void openDiagnostics(r)}>
                    诊断
                  </Button>
                  <Button size="small" type="link" icon={<FileTextOutlined />} onClick={() => void openLogs(r)}>
                    提取日志
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      </Card>

      <Modal
        title={scaleTarget ? `扩缩容与负载均衡配置 · ${scaleTarget.service}` : '扩缩容配置'}
        open={Boolean(scaleTarget)}
        onCancel={() => setScaleTarget(undefined)}
        onOk={() => void submitScale()}
        confirmLoading={scaling}
        okText="保存至基座库并立即应用"
      >
        <Space direction="vertical" size={14} style={{ width: '100%', paddingTop: 8 }}>
          <div>
            <div style={{ marginBottom: 4, fontSize: 13 }}>期望副本数（1 ~ 16，多副本自动进入负载均衡）</div>
            <InputNumber
              min={1}
              max={16}
              value={scaleReplicas}
              onChange={(v) => setScaleReplicas(Number(v) || 1)}
              style={{ width: '100%' }}
            />
          </div>
          <div>
            <div style={{ marginBottom: 4, fontSize: 13 }}>负载均衡策略</div>
            <Select
              value={scaleStrategy}
              onChange={setScaleStrategy}
              style={{ width: '100%' }}
              options={[
                { value: 'ROUND_ROBIN', label: 'ROUND_ROBIN（轮询）' },
                { value: 'LEAST_CONN', label: 'LEAST_CONN（最少连接）' },
                { value: 'IP_HASH', label: 'IP_HASH（会话粘滞）' },
              ]}
            />
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <div>
              <div style={{ fontSize: 13 }}>容器停止秒级自动顶替</div>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                副本主动/被动停止时自动启动新副本顶替，并保留停止旧容器供人工提取或删除
              </Typography.Text>
            </div>
            <Switch checked={scaleFailover} onChange={setScaleFailover} />
          </div>
        </Space>
      </Modal>

      <Drawer
        title={`容器日志提取 · ${logTitle}`}
        width={760}
        open={logOpen}
        onClose={() => setLogOpen(false)}
        extra={
          logTarget && (
            <Button
              size="small"
              icon={<DownloadOutlined />}
              onClick={() => void handleDownloadLogs(logTarget)}
            >
              下载 .log 归档
            </Button>
          )
        }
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
          {logLoading ? '正在提取最新 200 行日志...' : logContent}
        </pre>
      </Drawer>

      <Modal
        title={diagData ? `容器停机/运行诊断 · ${diagData.name}` : '容器诊断'}
        open={diagOpen}
        onCancel={() => setDiagOpen(false)}
        footer={null}
        width={620}
      >
        {diagLoading ? (
          <Typography.Text type="secondary">正在读取 Docker Inspect 诊断状态...</Typography.Text>
        ) : diagData ? (
          <Descriptions bordered size="small" column={2}>
            <Descriptions.Item label="所属服务">{diagData.service}</Descriptions.Item>
            <Descriptions.Item label="当前状态">
              <Tag color={diagData.running ? 'success' : 'warning'}>{diagData.state}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="退出码 (ExitCode)">
              <Tag color={diagData.exitCode === 0 ? 'green' : 'red'}>{diagData.exitCode}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="OOM 被内核强杀">
              {diagData.oomKilled ? <Tag color="red">是（OOMKilled）</Tag> : <Tag color="green">否</Tag>}
            </Descriptions.Item>
            <Descriptions.Item label="停机原因分析" span={2}>
              {diagData.exitHint}
            </Descriptions.Item>
            <Descriptions.Item label="累计重启次数">{diagData.restartCount}</Descriptions.Item>
            <Descriptions.Item label="健康探针">{diagData.healthStatus}</Descriptions.Item>
            <Descriptions.Item label="启动时间" span={2}>{diagData.startedAt || '—'}</Descriptions.Item>
            <Descriptions.Item label="停止时间" span={2}>{diagData.finishedAt || '—'}</Descriptions.Item>
          </Descriptions>
        ) : null}
      </Modal>
    </PageContainer>
  );
}
