import {
  ClusterOutlined,
  DatabaseOutlined,
  ExclamationCircleOutlined,
  ReloadOutlined,
  SettingOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import { PageContainer, ProCard } from '@ant-design/pro-components';
import {
  Alert,
  Badge,
  Button,
  Col,
  Progress,
  Row,
  Space,
  Statistic,
  Switch,
  Table,
  Tabs,
  Tag,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useCallback, useEffect, useMemo, useState } from 'react';
import EChart, { type EChartOption } from '@/components/EChart';
import InfraManager from '@/components/InfraManager';
import {
  fetchMiddlewareMetrics,
  type MiddlewareMetricsResponse,
  type RabbitQueueRow,
} from '@/services/platform';

function formatUptime(seconds?: number): string {
  if (!seconds || seconds <= 0) return '—';
  const days = Math.floor(seconds / 86400);
  const hours = Math.floor((seconds % 86400) / 3600);
  const mins = Math.floor((seconds % 3600) / 60);
  if (days > 0) return `${days}d ${hours}h`;
  if (hours > 0) return `${hours}h ${mins}m`;
  return `${mins}m`;
}

function formatBytes(bytes?: number): string {
  if (!bytes || bytes <= 0) return '0 B';
  if (bytes >= 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  if (bytes >= 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${bytes} B`;
}

export default function Middleware() {
  const [activeTab, setActiveTab] = useState<'monitor' | 'instances'>('monitor');
  const [metrics, setMetrics] = useState<MiddlewareMetricsResponse>();
  const [loading, setLoading] = useState(false);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [lastUpdated, setLastUpdated] = useState('');
  const [error, setError] = useState<string>();

  const loadMetrics = useCallback(async () => {
    setLoading(true);
    try {
      const data = await fetchMiddlewareMetrics();
      setMetrics(data);
      setLastUpdated(new Date().toLocaleTimeString('zh-CN', { hour12: false }));
      setError(undefined);
    } catch (ex) {
      setError((ex as Error).message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadMetrics();
  }, [loadMetrics]);

  useEffect(() => {
    if (!autoRefresh || activeTab !== 'monitor') return undefined;
    const timer = window.setInterval(loadMetrics, 10000);
    return () => window.clearInterval(timer);
  }, [autoRefresh, activeTab, loadMetrics]);

  const redis = metrics?.redis;
  const mq = metrics?.rabbitmq;
  const history = metrics?.history ?? [];

  const redisChartOption = useMemo<EChartOption>(
    () => ({
      tooltip: { trigger: 'axis' },
      legend: { data: ['QPS (ops/s)', '命中率 (%)'], top: 0, textStyle: { fontSize: 12 } },
      grid: { top: 32, left: 46, right: 46, bottom: 24 },
      xAxis: {
        type: 'category',
        boundaryGap: false,
        data: history.map((p) => p.time),
        axisLabel: { color: '#64748b', fontSize: 11 },
      },
      yAxis: [
        {
          type: 'value',
          name: 'ops/s',
          nameTextStyle: { color: '#64748b', fontSize: 11 },
          splitLine: { lineStyle: { color: '#f1f5f9' } },
          axisLabel: { color: '#64748b', fontSize: 11 },
        },
        {
          type: 'value',
          name: '%',
          min: 0,
          max: 100,
          nameTextStyle: { color: '#64748b', fontSize: 11 },
          splitLine: { show: false },
          axisLabel: { color: '#64748b', fontSize: 11 },
        },
      ],
      series: [
        {
          name: 'QPS (ops/s)',
          type: 'line',
          smooth: true,
          showSymbol: false,
          data: history.map((p) => p.redisOpsPerSec),
          itemStyle: { color: '#1677ff' },
          areaStyle: { color: 'rgba(22, 119, 255, 0.12)' },
        },
        {
          name: '命中率 (%)',
          type: 'line',
          yAxisIndex: 1,
          smooth: true,
          showSymbol: false,
          data: history.map((p) => p.redisHitRate),
          itemStyle: { color: '#10b981' },
        },
      ],
    }),
    [history],
  );

  const mqChartOption = useMemo<EChartOption>(
    () => ({
      tooltip: { trigger: 'axis' },
      legend: {
        data: ['发布速率 (msg/s)', '消费速率 (msg/s)', '待消费积压'],
        top: 0,
        textStyle: { fontSize: 12 },
      },
      grid: { top: 32, left: 46, right: 46, bottom: 24 },
      xAxis: {
        type: 'category',
        data: history.map((p) => p.time),
        axisLabel: { color: '#64748b', fontSize: 11 },
      },
      yAxis: [
        {
          type: 'value',
          name: 'msg/s',
          nameTextStyle: { color: '#64748b', fontSize: 11 },
          splitLine: { lineStyle: { color: '#f1f5f9' } },
          axisLabel: { color: '#64748b', fontSize: 11 },
        },
        {
          type: 'value',
          name: '条',
          minInterval: 1,
          nameTextStyle: { color: '#64748b', fontSize: 11 },
          splitLine: { show: false },
          axisLabel: { color: '#64748b', fontSize: 11 },
        },
      ],
      series: [
        {
          name: '发布速率 (msg/s)',
          type: 'line',
          smooth: true,
          showSymbol: false,
          data: history.map((p) => p.mqPublishRate),
          itemStyle: { color: '#f59e0b' },
        },
        {
          name: '消费速率 (msg/s)',
          type: 'line',
          smooth: true,
          showSymbol: false,
          data: history.map((p) => p.mqDeliverRate),
          itemStyle: { color: '#10b981' },
        },
        {
          name: '待消费积压',
          type: 'bar',
          yAxisIndex: 1,
          barMaxWidth: 18,
          data: history.map((p) => p.mqReadyMessages),
          itemStyle: { color: 'rgba(99, 102, 241, 0.35)', borderRadius: [3, 3, 0, 0] },
        },
      ],
    }),
    [history],
  );

  const queueColumns: ColumnsType<RabbitQueueRow> = [
    {
      title: '队列名称',
      dataIndex: 'name',
      render: (name: string, row) => (
        <Space size={6}>
          <Typography.Text code>{name}</Typography.Text>
          {row.dlq ? <Tag color="red">DLQ 死信</Tag> : null}
        </Space>
      ),
    },
    {
      title: 'Vhost',
      dataIndex: 'vhost',
      width: 90,
    },
    {
      title: '状态',
      dataIndex: 'state',
      width: 96,
      render: (state: string) => (
        <Tag color={state === 'running' ? 'green' : 'orange'}>{state || 'unknown'}</Tag>
      ),
    },
    {
      title: '总消息',
      dataIndex: 'messages',
      width: 96,
      align: 'right',
    },
    {
      title: '待消费 (Ready)',
      dataIndex: 'messagesReady',
      width: 120,
      align: 'right',
      render: (val: number, row) => (
        <span
          style={{
            color: (row.dlq && val > 0) || val >= 1000 ? '#cf1322' : undefined,
            fontWeight: val > 0 ? 600 : 400,
          }}
        >
          {val}
        </span>
      ),
    },
    {
      title: '未确认 (Unacked)',
      dataIndex: 'messagesUnacked',
      width: 130,
      align: 'right',
    },
    {
      title: '消费者',
      dataIndex: 'consumers',
      width: 96,
      align: 'right',
      render: (val: number, row) =>
        !row.dlq && val === 0 && row.messagesReady > 0 ? (
          <Tag color="warning">0 (无消费)</Tag>
        ) : (
          val
        ),
    },
    {
      title: '发布 / 消费 (msg/s)',
      key: 'rates',
      width: 155,
      align: 'right',
      render: (_, row) => `${row.publishRate.toFixed(1)} / ${row.deliverRate.toFixed(1)}`,
    },
    {
      title: '队列内存',
      dataIndex: 'memoryBytes',
      width: 110,
      align: 'right',
      render: (val: number) => formatBytes(val),
    },
  ];

  const monitorView = (
    <Space direction="vertical" size={14} style={{ width: '100%' }}>
      {error ? <Alert type="error" showIcon message={`指标拉取失败：${error}`} /> : null}

      {mq && mq.dlqMessages > 0 ? (
        <Alert
          type="warning"
          showIcon
          icon={<ExclamationCircleOutlined />}
          message={`死信队列积压告警：检测到 ${mq.dlqMessages} 条死信消息（lqedu.dlq），请及时排查异常消费逻辑。`}
        />
      ) : null}

      {redis && redis.evictedKeys > 0 ? (
        <Alert
          type="warning"
          showIcon
          message={`Redis 缓存淘汰提示：累计淘汰 ${redis.evictedKeys} 个 Key，当前内存占用 ${redis.memoryUsagePercent.toFixed(1)}%。`}
        />
      ) : null}

      <Row gutter={[14, 14]}>
        <Col xs={24} lg={12}>
          <ProCard
            bordered
            size="small"
            title={
              <Space size={8}>
                <DatabaseOutlined style={{ color: '#cf1322' }} />
                <span>Redis 缓存性能</span>
                <Badge
                  status={redis?.online ? 'success' : 'error'}
                  text={redis?.online ? '在线' : '离线'}
                />
                {redis?.version ? <Tag>v{redis.version}</Tag> : null}
                {redis?.online ? (
                  <Tag color={redis.aofEnabled ? 'green' : 'default'}>
                    {redis.aofEnabled ? 'AOF 已启用' : 'AOF 未启用'}
                  </Tag>
                ) : null}
              </Space>
            }
            extra={
              <Space size={6}>
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  {redis?.endpoint ?? '—'}
                </Typography.Text>
                {redis?.online ? <Tag color="blue">{redis.latencyMs} ms</Tag> : null}
              </Space>
            }
          >
            {redis && !redis.online ? (
              <Alert
                type="error"
                showIcon
                message={redis.error || 'Redis 暂不可达，请在「实例接入管理」核对地址与口令'}
              />
            ) : (
              <>
                <Row gutter={[12, 12]}>
                  <Col span={6}>
                    <Statistic title="瞬时 QPS" value={redis?.opsPerSec ?? 0} suffix="ops/s" />
                  </Col>
                  <Col span={6}>
                    <Statistic title="连接客户端" value={redis?.connectedClients ?? 0} />
                  </Col>
                  <Col span={6}>
                    <Statistic title="总 Key 数" value={redis?.totalKeys ?? 0} />
                  </Col>
                  <Col span={6}>
                    <Statistic
                      title="淘汰 Key"
                      value={redis?.evictedKeys ?? 0}
                      valueStyle={{ color: (redis?.evictedKeys ?? 0) > 0 ? '#cf1322' : undefined }}
                    />
                  </Col>
                </Row>

                <Row gutter={[16, 8]} style={{ marginTop: 14 }}>
                  <Col span={12}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12 }}>
                      <span style={{ color: '#64748b' }}>缓存命中率</span>
                      <span>
                        <strong>{(redis?.hitRate ?? 0).toFixed(1)}%</strong>
                      </span>
                    </div>
                    <Progress
                      percent={Number((redis?.hitRate ?? 0).toFixed(1))}
                      size="small"
                      showInfo={false}
                      strokeColor={(redis?.hitRate ?? 100) >= 85 ? '#10b981' : '#f59e0b'}
                    />
                  </Col>
                  <Col span={12}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12 }}>
                      <span style={{ color: '#64748b' }}>
                        内存 ({redis?.usedMemoryHuman ?? '0B'} / {redis?.maxMemoryHuman ?? '—'})
                      </span>
                      <span>
                        <strong>{(redis?.memoryUsagePercent ?? 0).toFixed(1)}%</strong>
                      </span>
                    </div>
                    <Progress
                      percent={Number((redis?.memoryUsagePercent ?? 0).toFixed(1))}
                      size="small"
                      showInfo={false}
                      strokeColor={(redis?.memoryUsagePercent ?? 0) >= 85 ? '#ef4444' : '#1677ff'}
                    />
                  </Col>
                </Row>

                <div
                  style={{
                    marginTop: 10,
                    display: 'flex',
                    justifyContent: 'space-between',
                    fontSize: 12,
                    color: '#64748b',
                  }}
                >
                  <span>内存碎片率：{redis?.memFragmentationRatio?.toFixed(2) ?? '—'}</span>
                  <span>过期键：{redis?.expiredKeys ?? 0}</span>
                  <span>运行时长：{formatUptime(redis?.uptimeSeconds)}</span>
                </div>
              </>
            )}
          </ProCard>
        </Col>

        <Col xs={24} lg={12}>
          <ProCard
            bordered
            size="small"
            title={
              <Space size={8}>
                <ClusterOutlined style={{ color: '#fa8c16' }} />
                <span>RabbitMQ 消息队列性能</span>
                <Badge
                  status={mq?.online ? 'success' : 'error'}
                  text={mq?.online ? '在线' : '离线'}
                />
                {mq?.version ? <Tag>v{mq.version}</Tag> : null}
              </Space>
            }
            extra={
              <Space size={6}>
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  {mq?.endpoint ?? '—'}
                </Typography.Text>
                {mq?.online ? <Tag color="blue">{mq.latencyMs} ms</Tag> : null}
              </Space>
            }
          >
            {mq && !mq.online ? (
              <Alert
                type="error"
                showIcon
                message={mq.error || 'RabbitMQ Management API 暂不可达，请核对管理端口 15672 与凭据'}
              />
            ) : (
              <>
                <Row gutter={[12, 12]}>
                  <Col span={6}>
                    <Statistic
                      title="发布速率"
                      value={mq?.publishRate ?? 0}
                      precision={1}
                      suffix="msg/s"
                    />
                  </Col>
                  <Col span={6}>
                    <Statistic
                      title="消费速率"
                      value={mq?.deliverRate ?? 0}
                      precision={1}
                      suffix="msg/s"
                    />
                  </Col>
                  <Col span={6}>
                    <Statistic
                      title="待消费 (Ready)"
                      value={mq?.messagesReady ?? 0}
                      valueStyle={{ color: (mq?.messagesReady ?? 0) >= 1000 ? '#cf1322' : undefined }}
                    />
                  </Col>
                  <Col span={6}>
                    <Statistic
                      title="死信 (DLQ)"
                      value={mq?.dlqMessages ?? 0}
                      valueStyle={{ color: (mq?.dlqMessages ?? 0) > 0 ? '#cf1322' : '#10b981' }}
                    />
                  </Col>
                </Row>

                <Row gutter={[12, 8]} style={{ marginTop: 14 }}>
                  <Col span={6}>
                    <div style={{ fontSize: 12, color: '#64748b' }}>未确认 (Unacked)</div>
                    <div style={{ fontSize: 16, fontWeight: 600 }}>{mq?.messagesUnacked ?? 0}</div>
                  </Col>
                  <Col span={6}>
                    <div style={{ fontSize: 12, color: '#64748b' }}>连接 / 信道</div>
                    <div style={{ fontSize: 16, fontWeight: 600 }}>
                      {mq?.connections ?? 0} / {mq?.channels ?? 0}
                    </div>
                  </Col>
                  <Col span={6}>
                    <div style={{ fontSize: 12, color: '#64748b' }}>消费者数</div>
                    <div style={{ fontSize: 16, fontWeight: 600 }}>{mq?.consumers ?? 0}</div>
                  </Col>
                  <Col span={6}>
                    <div style={{ fontSize: 12, color: '#64748b' }}>交换机 / 队列</div>
                    <div style={{ fontSize: 16, fontWeight: 600 }}>
                      {mq?.exchanges ?? 0} / {mq?.queueCount ?? 0}
                    </div>
                  </Col>
                </Row>

                <div
                  style={{
                    marginTop: 10,
                    display: 'flex',
                    justifyContent: 'space-between',
                    fontSize: 12,
                    color: '#64748b',
                  }}
                >
                  <span>总在途消息：{mq?.totalMessages ?? 0}</span>
                  <span>标准拓扑：lqedu.events.topic → 5 业务队列 + lqedu.dlq</span>
                </div>
              </>
            )}
          </ProCard>
        </Col>
      </Row>

      <Row gutter={[14, 14]}>
        <Col xs={24} lg={12}>
          <ProCard bordered size="small" title="Redis QPS 与命中率趋势（近 30 次采样）">
            <EChart option={redisChartOption} height={220} />
          </ProCard>
        </Col>
        <Col xs={24} lg={12}>
          <ProCard bordered size="small" title="RabbitMQ 吞吐速率与消息积压趋势（近 30 次采样）">
            <EChart option={mqChartOption} height={220} />
          </ProCard>
        </Col>
      </Row>

      <ProCard
        bordered
        size="small"
        title={`RabbitMQ 队列监控明细（共 ${mq?.queues?.length ?? 0} 个）`}
      >
        <Table<RabbitQueueRow>
          rowKey={(row) => `${row.vhost}:${row.name}`}
          size="small"
          pagination={false}
          dataSource={mq?.queues ?? []}
          columns={queueColumns}
          locale={{ emptyText: mq?.online ? '当前无队列数据' : 'RabbitMQ 离线，暂无队列明细' }}
        />
      </ProCard>
    </Space>
  );

  return (
    <PageContainer
      title="中间件"
      subTitle="Redis 缓存与 RabbitMQ 消息队列监控及接入"
      extra={
        activeTab === 'monitor'
          ? [
              <Space key="controls" size={10}>
                {lastUpdated ? (
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    采样于 {lastUpdated}
                  </Typography.Text>
                ) : null}
                <Switch
                  size="small"
                  checked={autoRefresh}
                  onChange={setAutoRefresh}
                  checkedChildren="10s 刷新"
                  unCheckedChildren="已暂停"
                />
                <Button
                  size="small"
                  icon={<ReloadOutlined />}
                  loading={loading}
                  onClick={loadMetrics}
                >
                  立即采样
                </Button>
              </Space>,
            ]
          : undefined
      }
    >
      <Tabs
        activeKey={activeTab}
        onChange={(key) => setActiveTab(key as 'monitor' | 'instances')}
        items={[
          {
            key: 'monitor',
            label: (
              <span>
                <ThunderboltOutlined /> 实时性能监控
              </span>
            ),
            children: monitorView,
          },
          {
            key: 'instances',
            label: (
              <span>
                <SettingOutlined /> 实例接入管理
              </span>
            ),
            children: (
              <InfraManager
                embedded
                title="中间件"
                subTitle="Redis / RabbitMQ"
                kinds={[
                  { value: 'REDIS', label: 'Redis' },
                  { value: 'RABBITMQ', label: 'RabbitMQ' },
                ]}
                addText="新增中间件"
                usernameLabel="用户名"
                secretLabel="口令 / 密钥"
                endpointPlaceholder="127.0.0.1:6379 或 127.0.0.1:5672"
                middlewareFields
              />
            ),
          },
        ]}
      />
    </PageContainer>
  );
}
