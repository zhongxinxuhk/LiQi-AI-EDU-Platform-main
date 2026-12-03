import {
  AlertOutlined,
  CheckOutlined,
  PauseCircleOutlined,
  PlusOutlined,
  ReloadOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import {
  ModalForm,
  PageContainer,
  ProFormDigit,
  ProFormSelect,
  ProFormSwitch,
  ProFormText,
  ProFormTextArea,
  ProTable,
  type ProColumns,
} from '@ant-design/pro-components';
import {
  Button,
  Card,
  Col,
  Empty,
  Popconfirm,
  Progress,
  Row,
  Segmented,
  Select,
  Space,
  Statistic,
  Tabs,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ackAlertEvent,
  createAlertRule,
  createSlo,
  deleteAlertRule,
  deleteSlo,
  evaluateAlerts,
  getAlertSummary,
  listAlertEvents,
  listAlertRules,
  listServices,
  listSlos,
  silenceAlertEvent,
  silenceAlertRule,
  updateAlertRule,
  updateSlo,
  type AlertEventRow,
  type AlertRuleInput,
  type AlertRuleRow,
  type AlertSummary,
  type AlertMetric,
  type ServiceRow,
  type SloInput,
  type SloRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

const metricMeta: Record<AlertMetric, { label: string; unit: string }> = {
  INSTANCE_DOWN: { label: '实例离线', unit: '个' },
  SERVICE_DOWN: { label: '服务不可用', unit: '' },
  PROBE_FAILURE_RATE: { label: '探测失败率', unit: '%' },
  P95_LATENCY: { label: 'P95 时延', unit: 'ms' },
};

const metricOptions = Object.entries(metricMeta).map(([value, meta]) => ({
  value,
  label: meta.label,
}));

const severityMeta: Record<string, { label: string; color: string }> = {
  CRITICAL: { label: '严重', color: 'red' },
  WARNING: { label: '警告', color: 'orange' },
  INFO: { label: '提示', color: 'blue' },
};

const eventStatusMeta: Record<string, { label: string; color: string }> = {
  FIRING: { label: '触发中', color: 'red' },
  ACKED: { label: '已确认', color: 'orange' },
  RESOLVED: { label: '已恢复', color: 'green' },
};

const sloStatusMeta: Record<string, { label: string; color: string }> = {
  HEALTHY: { label: '达标', color: 'green' },
  AT_RISK: { label: '预算紧张', color: 'orange' },
  BREACHED: { label: '已违约', color: 'red' },
  NO_DATA: { label: '无数据', color: 'default' },
};

function metricValue(metric: AlertMetric, value?: number | null) {
  if (value === undefined || value === null) return '—';
  if (metric === 'PROBE_FAILURE_RATE') return `${Number(value).toFixed(1)}%`;
  if (metric === 'P95_LATENCY') return `${Math.round(Number(value))}ms`;
  if (metric === 'INSTANCE_DOWN') return `${Math.round(Number(value))} 个`;
  return Number(value) > 0 ? 'DOWN' : '正常';
}

export default function Alerts() {
  const [tab, setTab] = useState('rules');
  const [rules, setRules] = useState<AlertRuleRow[]>([]);
  const [events, setEvents] = useState<AlertEventRow[]>([]);
  const [slos, setSlos] = useState<SloRow[]>([]);
  const [services, setServices] = useState<ServiceRow[]>([]);
  const [summary, setSummary] = useState<AlertSummary>();
  const [loading, setLoading] = useState(false);
  const [ruleOpen, setRuleOpen] = useState(false);
  const [editingRule, setEditingRule] = useState<AlertRuleRow>();
  const [sloOpen, setSloOpen] = useState(false);
  const [editingSlo, setEditingSlo] = useState<SloRow>();
  const [eventStatus, setEventStatus] = useState('ALL');
  const [eventSeverity, setEventSeverity] = useState<string>();
  const [eventService, setEventService] = useState<string>();

  const loadAll = useCallback(async () => {
    setLoading(true);
    try {
      const [ruleRows, eventRows, sloRows, summaryRow, serviceRows] = await Promise.all([
        listAlertRules(),
        listAlertEvents({ limit: 200 }),
        listSlos(),
        getAlertSummary(),
        listServices().catch(() => []),
      ]);
      setRules(ruleRows);
      setEvents(eventRows);
      setSlos(sloRows);
      setSummary(summaryRow);
      setServices(serviceRows);
    } catch (error) {
      message.error(`告警数据加载失败：${(error as Error).message}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  useEffect(() => {
    if (tab !== 'events') return undefined;
    const timer = window.setInterval(async () => {
      try {
        const [eventRows, summaryRow] = await Promise.all([
          listAlertEvents({ limit: 200 }),
          getAlertSummary(),
        ]);
        setEvents(eventRows);
        setSummary(summaryRow);
      } catch {
        // 轮询失败不覆盖当前列表，等待下一次刷新
      }
    }, 10_000);
    return () => window.clearInterval(timer);
  }, [tab]);

  const filteredEvents = useMemo(() => {
    return events.filter((event) => {
      if (eventStatus !== 'ALL' && event.status !== eventStatus) return false;
      if (eventSeverity && event.severity !== eventSeverity) return false;
      if (eventService && event.service_code !== eventService) return false;
      return true;
    });
  }, [events, eventStatus, eventSeverity, eventService]);

  const eventCounts = useMemo(
    () => ({
      ALL: events.length,
      FIRING: events.filter((event) => event.status === 'FIRING').length,
      ACKED: events.filter((event) => event.status === 'ACKED').length,
      RESOLVED: events.filter((event) => event.status === 'RESOLVED').length,
    }),
    [events],
  );

  const submitRule = async (values: Record<string, unknown>) => {
    const payload: AlertRuleInput = {
      name: String(values.name),
      serviceCode: values.serviceCode ? String(values.serviceCode) : undefined,
      metric: values.metric as AlertMetric,
      comparator: String(values.comparator),
      threshold: Number(values.threshold),
      windowMinutes: Number(values.windowMinutes),
      severity: String(values.severity),
      enabled: values.enabled !== false,
      description: values.description ? String(values.description) : undefined,
    };
    try {
      if (editingRule) {
        await updateAlertRule(editingRule.id, payload);
        message.success('告警规则已更新');
      } else {
        await createAlertRule(payload);
        message.success('告警规则已创建');
      }
    } catch (error) {
      message.error((error as Error).message);
      return false;
    }
    setRuleOpen(false);
    setEditingRule(undefined);
    await loadAll();
    return true;
  };

  const submitSlo = async (values: Record<string, unknown>) => {
    const payload: SloInput = {
      name: String(values.name),
      serviceCode: String(values.serviceCode),
      metric: values.metric as 'AVAILABILITY' | 'P95_LATENCY',
      target: Number(values.targetPercent) / 100,
      thresholdMs: values.thresholdMs ? Number(values.thresholdMs) : undefined,
      windowDays: Number(values.windowDays),
      enabled: values.enabled !== false,
      description: values.description ? String(values.description) : undefined,
    };
    try {
      if (editingSlo) {
        await updateSlo(editingSlo.id, payload);
        message.success('SLO 已更新');
      } else {
        await createSlo(payload);
        message.success('SLO 已创建');
      }
    } catch (error) {
      message.error((error as Error).message);
      return false;
    }
    setSloOpen(false);
    setEditingSlo(undefined);
    await loadAll();
    return true;
  };

  const runEvaluate = async () => {
    try {
      const result = await evaluateAlerts();
      message.success(
        `已评估 ${result.evaluated} 项，触发 ${result.firing} 项，新增 ${result.created} 条事件，恢复 ${result.resolved} 条`,
      );
      await loadAll();
    } catch (error) {
      message.error((error as Error).message);
    }
  };

  const ruleColumns: ProColumns<AlertRuleRow>[] = [
    {
      title: '规则',
      dataIndex: 'name',
      width: 260,
      render: (_, row) => (
        <span>
          <Typography.Text strong>{row.name}</Typography.Text>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>
            {row.description || '按规则条件持续评估'}
          </div>
        </span>
      ),
    },
    {
      title: '范围',
      dataIndex: 'service_code',
      width: 150,
      render: (_, row) =>
        row.service_code ? (
          <span>
            {row.service_name || row.service_code}
            <div style={{ color: '#8c96a8', fontSize: 12 }}>{row.service_code}</div>
          </span>
        ) : (
          <Tag color="processing">全部服务</Tag>
        ),
    },
    {
      title: '触发条件',
      dataIndex: 'threshold',
      width: 230,
      render: (_, row) => {
        const meta = metricMeta[row.metric];
        return (
          <span>
            {meta?.label ?? row.metric}
            <div style={{ color: '#8c96a8', fontSize: 12 }}>
              {row.comparator === '>=' ? '≥' : row.comparator} {row.threshold}
              {meta?.unit} · 近 {row.window_minutes} 分钟
            </div>
          </span>
        );
      },
    },
    {
      title: '级别',
      dataIndex: 'severity',
      width: 90,
      render: (_, row) => {
        const meta = severityMeta[row.severity] ?? { label: row.severity, color: 'default' };
        return <Tag color={meta.color}>{meta.label}</Tag>;
      },
    },
    {
      title: '状态',
      dataIndex: 'enabled',
      width: 170,
      render: (_, row) => (
        <Space size={[4, 4]} wrap>
          <Tag color={row.enabled === 1 ? 'green' : 'default'}>
            {row.enabled === 1 ? '已启用' : '已停用'}
          </Tag>
          {row.silenced === 1 && (
            <Tag color="gold">静默至 {formatLocalTime(row.silence_until)}</Tag>
          )}
        </Space>
      ),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 200,
      render: (_, row) => [
        <a
          key="edit"
          onClick={() => {
            setEditingRule(row);
            setRuleOpen(true);
          }}
        >
          编辑
        </a>,
        <a
          key="silence"
          onClick={async () => {
            try {
              await silenceAlertRule(row.id, 30);
              message.success('规则已静默 30 分钟');
              await loadAll();
            } catch (error) {
              message.error((error as Error).message);
            }
          }}
        >
          静默30分
        </a>,
        <Popconfirm
          key="delete"
          title="删除该规则？"
          description="规则产生的历史事件也会一并删除。"
          onConfirm={async () => {
            await deleteAlertRule(row.id);
            message.success('规则已删除');
            await loadAll();
          }}
        >
          <a style={{ color: '#cf1322' }}>删除</a>
        </Popconfirm>,
      ],
    },
  ];

  const eventColumns: ProColumns<AlertEventRow>[] = [
    {
      title: '级别',
      dataIndex: 'severity',
      width: 80,
      render: (_, row) => {
        const meta = severityMeta[row.severity] ?? { label: row.severity, color: 'default' };
        return <Tag color={meta.color}>{meta.label}</Tag>;
      },
    },
    {
      title: '事件',
      dataIndex: 'summary',
      render: (_, row) => (
        <span>
          <Typography.Text strong>{row.summary}</Typography.Text>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>{row.detail}</div>
        </span>
      ),
    },
    {
      title: '服务',
      dataIndex: 'service_code',
      width: 150,
      render: (_, row) => (
        <span>
          {row.service_name || row.service_code}
          <div style={{ color: '#8c96a8', fontSize: 12 }}>{row.service_code}</div>
        </span>
      ),
    },
    {
      title: '指标值',
      dataIndex: 'metric_value',
      width: 110,
      render: (_, row) => metricValue(row.metric, row.metric_value),
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 150,
      render: (_, row) => {
        const meta =
          eventStatusMeta[row.status] ?? { label: row.status, color: 'default' };
        return (
          <Space size={[4, 4]} wrap>
            <Tag color={meta.color}>{meta.label}</Tag>
            {row.silenced_until && row.status !== 'RESOLVED' && (
              <Tag color="gold">静默至 {formatLocalTime(row.silenced_until)}</Tag>
            )}
          </Space>
        );
      },
    },
    {
      title: '开始 / 最近',
      dataIndex: 'started_at',
      width: 170,
      render: (_, row) => (
        <span style={{ fontSize: 12 }}>
          {formatLocalTime(row.started_at)}
          <div style={{ color: '#8c96a8' }}>最近 {formatLocalTime(row.last_seen_at)}</div>
        </span>
      ),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 150,
      render: (_, row) =>
        row.status === 'RESOLVED'
          ? [<Typography.Text key="done" type="secondary">—</Typography.Text>]
          : [
              <a
                key="ack"
                onClick={async () => {
                  try {
                    await ackAlertEvent(row.id);
                    message.success('事件已确认');
                    await loadAll();
                  } catch (error) {
                    message.error((error as Error).message);
                  }
                }}
              >
                {row.status === 'ACKED' ? '再次确认' : '确认'}
              </a>,
              <a
                key="silence"
                onClick={async () => {
                  try {
                    await silenceAlertEvent(row.id, 30);
                    message.success('事件已静默 30 分钟');
                    await loadAll();
                  } catch (error) {
                    message.error((error as Error).message);
                  }
                }}
              >
                静默30分
              </a>,
            ],
    },
  ];

  const sloColumns: ProColumns<SloRow>[] = [
    {
      title: '服务',
      dataIndex: 'service_code',
      width: 160,
      render: (_, row) => (
        <span>
          {row.service_name || row.service_code}
          <div style={{ color: '#8c96a8', fontSize: 12 }}>{row.service_code}</div>
        </span>
      ),
    },
    {
      title: 'SLO',
      dataIndex: 'name',
      render: (_, row) => (
        <span>
          <Typography.Text strong>{row.name}</Typography.Text>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>
            {row.metric === 'AVAILABILITY'
              ? '探测成功率'
              : `p95 ≤ ${row.threshold_ms ?? '—'}ms 的分钟占比`}
          </div>
        </span>
      ),
    },
    {
      title: '目标',
      dataIndex: 'target_percent',
      width: 110,
      render: (_, row) => `${row.target_percent ?? '—'}%`,
    },
    {
      title: '窗口',
      dataIndex: 'window_days',
      width: 90,
      render: (_, row) => `${row.effective_window_days} 天`,
    },
    {
      title: '达标率',
      dataIndex: 'attainment_percent',
      width: 170,
      render: (_, row) => {
        const meta = sloStatusMeta[row.status] ?? sloStatusMeta.NO_DATA;
        if (row.attainment_percent === null || row.attainment_percent === undefined) {
          return <Typography.Text type="secondary">—</Typography.Text>;
        }
        return (
          <Progress
            percent={Math.min(100, row.attainment_percent)}
            size="small"
            status={row.status === 'BREACHED' ? 'exception' : undefined}
            format={(percent) => `${percent?.toFixed(2)}%`}
            strokeColor={meta.color === 'red' ? '#cf1322' : undefined}
          />
        );
      },
    },
    {
      title: '错误预算',
      dataIndex: 'error_budget_remaining_percent',
      width: 110,
      render: (_, row) =>
        row.error_budget_remaining_percent === null ||
        row.error_budget_remaining_percent === undefined
          ? '—'
          : `${row.error_budget_remaining_percent.toFixed(2)}%`,
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (_, row) => {
        const meta = sloStatusMeta[row.status] ?? sloStatusMeta.NO_DATA;
        return <Tag color={meta.color}>{meta.label}</Tag>;
      },
    },
    {
      title: '操作',
      valueType: 'option',
      width: 120,
      render: (_, row) => [
        <a
          key="edit"
          onClick={() => {
            setEditingSlo(row);
            setSloOpen(true);
          }}
        >
          编辑
        </a>,
        <Popconfirm
          key="delete"
          title="删除该 SLO？"
          onConfirm={async () => {
            await deleteSlo(row.id);
            message.success('SLO 已删除');
            await loadAll();
          }}
        >
          <a style={{ color: '#cf1322' }}>删除</a>
        </Popconfirm>,
      ],
    },
  ];

  return (
    <PageContainer
      title="告警与 SLO"
      subTitle="规则在底座编辑；事件按“规则 + 服务”归并，支持确认与静默；SLO 基于主动探测分钟聚合"
      extra={[
        <Button key="eval" type="primary" icon={<ThunderboltOutlined />} onClick={runEvaluate}>
          立即评估
        </Button>,
        <Button key="refresh" icon={<ReloadOutlined />} loading={loading} onClick={loadAll}>
          刷新
        </Button>,
      ]}
    >
      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        {[
          { label: '触发中', value: summary?.firing ?? 0, color: '#cf1322' },
          { label: '已确认', value: summary?.acked ?? 0, color: '#d48806' },
          { label: '严重', value: summary?.critical ?? 0, color: '#cf1322' },
          { label: '24h 已恢复', value: summary?.resolved_24h ?? 0, color: '#389e0d' },
          {
            label: 'SLO 风险/违约',
            value: (summary?.slo.at_risk ?? 0) + (summary?.slo.breached ?? 0),
            color: '#d48806',
          },
        ].map((item) => (
          <Col key={item.label} flex="1 1 150px">
            <Card size="small">
              <Statistic
                title={item.label}
                value={item.value}
                valueStyle={item.value > 0 ? { color: item.color } : undefined}
              />
            </Card>
          </Col>
        ))}
      </Row>

      <Tabs
        activeKey={tab}
        onChange={setTab}
        items={[
          {
            key: 'rules',
            label: `规则 ${rules.length}`,
            children: (
              <ProTable<AlertRuleRow>
                rowKey="id"
                search={false}
                options={false}
                loading={loading}
                dataSource={rules}
                columns={ruleColumns}
                pagination={false}
                toolBarRender={() => [
                  <Button
                    key="add"
                    type="primary"
                    icon={<PlusOutlined />}
                    onClick={() => {
                      setEditingRule(undefined);
                      setRuleOpen(true);
                    }}
                  >
                    新增规则
                  </Button>,
                ]}
                locale={{
                  emptyText: (
                    <Empty
                      image={Empty.PRESENTED_IMAGE_SIMPLE}
                      description="还没有告警规则；新增规则后按周期评估"
                    />
                  ),
                }}
              />
            ),
          },
          {
            key: 'events',
            label: `事件 ${events.length}`,
            children: (
              <Space direction="vertical" size={12} style={{ width: '100%' }}>
                <Space wrap>
                  <Segmented
                    value={eventStatus}
                    onChange={(value) => setEventStatus(String(value))}
                    options={[
                      { label: `全部 ${eventCounts.ALL}`, value: 'ALL' },
                      { label: `触发中 ${eventCounts.FIRING}`, value: 'FIRING' },
                      { label: `已确认 ${eventCounts.ACKED}`, value: 'ACKED' },
                      { label: `已恢复 ${eventCounts.RESOLVED}`, value: 'RESOLVED' },
                    ]}
                  />
                  <Select
                    allowClear
                    placeholder="全部级别"
                    style={{ width: 130 }}
                    value={eventSeverity}
                    onChange={setEventSeverity}
                    options={Object.entries(severityMeta).map(([value, meta]) => ({
                      value,
                      label: meta.label,
                    }))}
                  />
                  <Select
                    allowClear
                    showSearch
                    optionFilterProp="label"
                    placeholder="全部服务"
                    style={{ width: 200 }}
                    value={eventService}
                    onChange={setEventService}
                    options={services.map((service) => ({
                      value: service.code,
                      label: `${service.name}（${service.code}）`,
                    }))}
                  />
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    事件列表每 10 秒自动刷新
                  </Typography.Text>
                </Space>
                <ProTable<AlertEventRow>
                  rowKey="id"
                  search={false}
                  options={false}
                  loading={loading}
                  dataSource={filteredEvents}
                  columns={eventColumns}
                  pagination={{ pageSize: 10, showSizeChanger: false }}
                  locale={{
                    emptyText: (
                      <Empty
                        image={Empty.PRESENTED_IMAGE_SIMPLE}
                        description={
                          eventStatus === 'ALL' ? '暂无告警事件' : '当前筛选下没有事件'
                        }
                      />
                    ),
                  }}
                />
              </Space>
            ),
          },
          {
            key: 'slo',
            label: `SLO ${slos.length}`,
            children: (
              <ProTable<SloRow>
                rowKey="id"
                search={false}
                options={false}
                loading={loading}
                dataSource={slos}
                columns={sloColumns}
                pagination={false}
                toolBarRender={() => [
                  <Button
                    key="add"
                    type="primary"
                    icon={<PlusOutlined />}
                    onClick={() => {
                      setEditingSlo(undefined);
                      setSloOpen(true);
                    }}
                  >
                    新增 SLO
                  </Button>,
                ]}
                locale={{
                  emptyText: (
                    <Empty
                      image={Empty.PRESENTED_IMAGE_SIMPLE}
                      description="还没有 SLO；按探测成功率或 p95 时延定义目标"
                    />
                  ),
                }}
              />
            ),
          },
        ]}
      />

      <ModalForm
        title={editingRule ? '编辑告警规则' : '新增告警规则'}
        open={ruleOpen}
        onOpenChange={(value) => {
          setRuleOpen(value);
          if (!value) setEditingRule(undefined);
        }}
        initialValues={
          editingRule
            ? {
                name: editingRule.name,
                serviceCode: editingRule.service_code || undefined,
                metric: editingRule.metric,
                comparator: editingRule.comparator,
                threshold: editingRule.threshold,
                windowMinutes: editingRule.window_minutes,
                severity: editingRule.severity,
                enabled: editingRule.enabled === 1,
                description: editingRule.description || undefined,
              }
            : {
                metric: 'INSTANCE_DOWN',
                comparator: '>=',
                threshold: 1,
                windowMinutes: 5,
                severity: 'WARNING',
                enabled: true,
              }
        }
        onFinish={submitRule}
        width={560}
      >
        <ProFormText
          name="name"
          label="规则名称"
          rules={[{ required: true, message: '请输入规则名称' }]}
        />
        <ProFormSelect
          name="serviceCode"
          label="服务范围"
          allowClear
          placeholder="留空表示全部服务"
          options={services.map((service) => ({
            value: service.code,
            label: `${service.name}（${service.code}）`,
          }))}
        />
        <ProFormSelect
          name="metric"
          label="告警指标"
          rules={[{ required: true }]}
          options={metricOptions}
        />
        <Space size={12} style={{ width: '100%' }} align="start">
          <ProFormSelect
            name="comparator"
            label="比较符"
            width="xs"
            rules={[{ required: true }]}
            options={[
              { value: '>=', label: '≥' },
              { value: '>', label: '>' },
            ]}
          />
          <ProFormDigit
            name="threshold"
            label="阈值（数量 / % / ms）"
            min={0}
            rules={[{ required: true, message: '请输入阈值' }]}
          />
          <ProFormDigit
            name="windowMinutes"
            label="评估窗口（分钟）"
            min={1}
            max={1440}
            rules={[{ required: true }]}
          />
        </Space>
        <ProFormSelect
          name="severity"
          label="告警级别"
          rules={[{ required: true }]}
          options={Object.entries(severityMeta).map(([value, meta]) => ({
            value,
            label: meta.label,
          }))}
        />
        <ProFormTextArea name="description" label="说明" />
        <ProFormSwitch name="enabled" label="启用规则" />
      </ModalForm>

      <ModalForm
        title={editingSlo ? '编辑 SLO' : '新增 SLO'}
        open={sloOpen}
        onOpenChange={(value) => {
          setSloOpen(value);
          if (!value) setEditingSlo(undefined);
        }}
        initialValues={
          editingSlo
            ? {
                serviceCode: editingSlo.service_code,
                name: editingSlo.name,
                metric: editingSlo.metric,
                targetPercent: editingSlo.target_percent,
                thresholdMs: editingSlo.threshold_ms || undefined,
                windowDays: editingSlo.effective_window_days,
                enabled: editingSlo.enabled === 1,
                description: editingSlo.description || undefined,
              }
            : {
                metric: 'AVAILABILITY',
                targetPercent: 99.9,
                windowDays: 7,
                enabled: true,
              }
        }
        onFinish={submitSlo}
        width={560}
      >
        <ProFormSelect
          name="serviceCode"
          label="服务"
          showSearch
          rules={[{ required: true, message: '请选择服务' }]}
          options={services.map((service) => ({
            value: service.code,
            label: `${service.name}（${service.code}）`,
          }))}
        />
        <ProFormText
          name="name"
          label="SLO 名称"
          rules={[{ required: true, message: '请输入 SLO 名称' }]}
        />
        <ProFormSelect
          name="metric"
          label="指标"
          rules={[{ required: true }]}
          options={[
            { value: 'AVAILABILITY', label: '探测成功率（可用性）' },
            { value: 'P95_LATENCY', label: 'p95 时延达标分钟占比' },
          ]}
        />
        <ProFormDigit
          name="targetPercent"
          label="目标（%）"
          min={0.01}
          max={99.99}
          fieldProps={{ addonAfter: '%' }}
          rules={[{ required: true, message: '请输入目标' }]}
        />
        <ProFormDigit
          name="thresholdMs"
          label="时延阈值（ms，时延 SLO 必填）"
          min={1}
        />
        <ProFormDigit
          name="windowDays"
          label="滚动窗口（天，最多 7 天）"
          min={1}
          max={7}
          rules={[{ required: true }]}
        />
        <ProFormTextArea name="description" label="说明" />
        <ProFormSwitch name="enabled" label="启用 SLO" />
      </ModalForm>
    </PageContainer>
  );
}
