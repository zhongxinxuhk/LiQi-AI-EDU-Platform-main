import {
  AlertOutlined,
  ApiOutlined,
  CheckCircleOutlined,
  CloudServerOutlined,
  DatabaseOutlined,
  HddOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons';
import { PageContainer, ProCard, ProTable, type ProColumns } from '@ant-design/pro-components';
import { history } from '@umijs/max';
import { Alert, Badge, Button, Col, Progress, Row, Space, Switch, Tag, Tooltip, Typography } from 'antd';
import { useCallback, useEffect, useMemo, useState } from 'react';
import EChart, { type EChartOption } from '@/components/EChart';
import { fetchHealth, fetchPing, type HealthResponse, type PingResponse } from '@/services/console';
import {
  getAlertSummary,
  listAudit,
  listDatasources,
  listMiddleware,
  listNotifyChannels,
  listServices,
  listSlos,
  listTasks,
  type AlertSummary,
  type AuditRow,
  type DatasourceRow,
  type MiddlewareRow,
  type NotifyChannelRow,
  type ServiceRow,
  type SloRow,
  type TaskRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

const taskStateMeta: Record<string, { color: string; hex: string; text: string }> = {
  SUCCEEDED: { color: 'success', hex: '#10b981', text: '成功' },
  RUNNING: { color: 'processing', hex: '#1677ff', text: '执行中' },
  QUEUED: { color: 'default', hex: '#94a3b8', text: '排队中' },
  PAUSED: { color: 'warning', hex: '#f59e0b', text: '已暂停' },
  FAILED: { color: 'error', hex: '#ef4444', text: '失败' },
  CANCELED: { color: 'default', hex: '#cbd5e1', text: '已取消' },
};

const componentNames: Record<string, string> = {
  db: '系统库 (SQLite)',
  diskSpace: '宿主机磁盘',
  livenessState: '存活探针',
  readinessState: '就绪探针',
  ping: 'HTTP Ping',
  ssl: 'SSL 证书',
};

const statusColor = (status: string) =>
  status === 'UP' ? 'green' : status === 'DOWN' ? 'red' : 'orange';

function parseTimestamp(raw?: string): Date | null {
  if (!raw) return null;
  const normalized = raw.includes('T') ? raw : `${raw.replace(' ', 'T')}Z`;
  const d = new Date(normalized);
  return Number.isNaN(d.getTime()) ? null : d;
}

function formatGiB(bytes?: unknown): string {
  if (typeof bytes !== 'number' || !Number.isFinite(bytes) || bytes <= 0) return '—';
  const gib = bytes / (1024 * 1024 * 1024);
  return gib >= 1024 ? `${(gib / 1024).toFixed(2)} TiB` : `${gib.toFixed(1)} GiB`;
}

export default function Welcome() {
  const [ping, setPing] = useState<PingResponse>();
  const [health, setHealth] = useState<HealthResponse>();
  const [services, setServices] = useState<ServiceRow[]>([]);
  const [infra, setInfra] = useState<MiddlewareRow[]>([]);
  const [datasources, setDatasources] = useState<DatasourceRow[]>([]);
  const [tasks, setTasks] = useState<TaskRow[]>([]);
  const [audits, setAudits] = useState<AuditRow[]>([]);
  const [alertSummary, setAlertSummary] = useState<AlertSummary>();
  const [slos, setSlos] = useState<SloRow[]>([]);
  const [notifyChannels, setNotifyChannels] = useState<NotifyChannelRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [lastUpdated, setLastUpdated] = useState<string>('');
  const [error, setError] = useState<string>();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [
        p,
        h,
        serviceRows,
        infraRows,
        dbRows,
        latestTasks,
        auditRows,
        alerts,
        sloRows,
        notifyRows,
      ] = await Promise.all([
        fetchPing(),
        fetchHealth(),
        listServices(),
        listMiddleware(),
        listDatasources(),
        listTasks(60),
        listAudit(120).catch(() => []),
        getAlertSummary().catch(() => undefined),
        listSlos().catch(() => []),
        listNotifyChannels().catch(() => []),
      ]);
      setPing(p);
      setHealth(h);
      setServices(serviceRows);
      setInfra(infraRows);
      setDatasources(dbRows);
      setTasks(latestTasks);
      setAudits(auditRows);
      setAlertSummary(alerts);
      setSlos(sloRows);
      setNotifyChannels(notifyRows);
      setLastUpdated(new Date().toLocaleTimeString('zh-CN', { hour12: false }));
      setError(undefined);
    } catch (exception) {
      setError((exception as Error).message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    if (!autoRefresh) return undefined;
    const timer = window.setInterval(load, 15000);
    return () => window.clearInterval(timer);
  }, [autoRefresh, load]);

  const middleware = useMemo(
    () => infra.filter((row) => ['REDIS', 'RABBITMQ'].includes(row.kind)),
    [infra],
  );
  const storage = useMemo(() => infra.filter((row) => row.kind === 'MINIO'), [infra]);
  const compute = useMemo(
    () => infra.filter((row) => ['OPENSTACK', 'PVE'].includes(row.kind)),
    [infra],
  );

  const serviceUp = services.filter((row) => row.state === 'UP').length;
  const serviceDown = services.filter((row) => row.state === 'DOWN').length;
  const serviceUnconfigured = services.filter((row) => !row.configured).length;
  const dbActive = datasources.filter((row) => row.state === 'ACTIVE').length;
  const dbTested = datasources.filter((row) => row.last_test_ok === 1).length;
  const infraUp = infra.filter((row) => row.state === 'UP').length;
  const notifyReady = notifyChannels.filter((row) => row.enabled === 1 && row.state === 'READY').length;

  const components = useMemo(
    () =>
      Object.entries(health?.components ?? {}).map(([name, component]) => ({
        name,
        label: componentNames[name] ?? name,
        status: component.status,
      })),
    [health],
  );
  const componentsUp = components.filter((c) => c.status === 'UP').length;

  const diskDetails = health?.components?.diskSpace?.details;
  const diskTotal = typeof diskDetails?.total === 'number' ? diskDetails.total : 0;
  const diskFree = typeof diskDetails?.free === 'number' ? diskDetails.free : 0;
  const diskUsedPct =
    diskTotal > 0 ? Math.min(100, Math.max(0, Math.round(((diskTotal - diskFree) / diskTotal) * 100))) : 0;

  // 综合健康评分（0-100）
  const healthScore = useMemo(() => {
    const configuredServices = services.filter((s) => s.configured);
    const serviceRatio = configuredServices.length
      ? configuredServices.filter((s) => s.state === 'UP').length / configuredServices.length
      : services.length
        ? serviceUp / services.length
        : 1;
    const compRatio = components.length ? componentsUp / components.length : health?.status === 'UP' ? 1 : 0;
    const dbRatio = datasources.length ? dbActive / datasources.length : 1;
    const alertPenalty = Math.min(25, (alertSummary?.critical ?? 0) * 10 + (alertSummary?.firing ?? 0) * 3);
    const raw = Math.round((serviceRatio * 45 + compRatio * 35 + dbRatio * 20) - alertPenalty);
    return Math.max(0, Math.min(100, raw));
  }, [services, serviceUp, components.length, componentsUp, health, datasources.length, dbActive, alertSummary]);

  // 图表 1：平台综合健康度仪表盘
  const healthGaugeOption = useMemo<EChartOption>(
    () => ({
      tooltip: {
        formatter: () =>
          `综合健康分：<b>${healthScore}</b> / 100<br/>探针正常：${componentsUp}/${components.length}<br/>服务在线：${serviceUp}/${services.length}<br/>活动告警：${alertSummary?.firing ?? 0}`,
      },
      series: [
        {
          type: 'gauge',
          startAngle: 205,
          endAngle: -25,
          min: 0,
          max: 100,
          radius: '92%',
          center: ['50%', '58%'],
          progress: {
            show: true,
            width: 14,
            roundCap: true,
            itemStyle: {
              color: healthScore >= 85 ? '#10b981' : healthScore >= 60 ? '#f59e0b' : '#ef4444',
            },
          },
          pointer: { show: false },
          axisLine: {
            roundCap: true,
            lineStyle: { width: 14, color: [[1, '#eef2f6']] },
          },
          axisTick: {
            distance: -22,
            splitNumber: 5,
            lineStyle: { width: 1, color: '#cbd5e1' },
          },
          splitLine: {
            distance: -26,
            length: 8,
            lineStyle: { width: 1.5, color: '#94a3b8' },
          },
          axisLabel: {
            distance: -6,
            color: '#94a3b8',
            fontSize: 10,
            formatter: (v: number) => (v === 0 || v === 50 || v === 100 ? String(v) : ''),
          },
          title: {
            offsetCenter: [0, '24%'],
            fontSize: 12,
            color: '#64748b',
          },
          detail: {
            valueAnimation: true,
            offsetCenter: [0, '-4%'],
            fontSize: 32,
            fontWeight: 700,
            color: '#0e2740',
            formatter: '{value}%',
          },
          data: [
            {
              value: healthScore,
              name: healthScore >= 85 ? '运行状态良好' : healthScore >= 60 ? '需关注降级项' : '存在告警/故障',
            },
          ],
        },
      ],
    }),
    [healthScore, componentsUp, components.length, serviceUp, services.length, alertSummary],
  );

  // 图表 2：全栈资源分布对比（堆叠柱状图）
  const resourceBarOption = useMemo<EChartOption>(() => {
    const categories = ['服务项', '数据源', '中间件', '对象存储', '算力节点', '通知渠道'];
    const healthy = [
      serviceUp,
      dbActive,
      middleware.filter((m) => m.state === 'UP').length,
      storage.filter((s) => s.state === 'UP').length,
      compute.filter((c) => c.state === 'UP').length,
      notifyReady,
    ];
    const abnormal = [
      serviceDown,
      datasources.filter((d) => d.state === 'ERROR' || d.last_test_ok === 0).length,
      middleware.filter((m) => m.state === 'DOWN').length,
      storage.filter((s) => s.state === 'DOWN').length,
      compute.filter((c) => c.state === 'DOWN').length,
      notifyChannels.filter((n) => n.enabled === 1 && n.state === 'UNKNOWN').length,
    ];
    const standby = [
      Math.max(0, services.length - healthy[0] - abnormal[0]),
      Math.max(0, datasources.length - healthy[1] - abnormal[1]),
      Math.max(0, middleware.length - healthy[2] - abnormal[2]),
      Math.max(0, storage.length - healthy[3] - abnormal[3]),
      Math.max(0, compute.length - healthy[4] - abnormal[4]),
      Math.max(0, notifyChannels.length - healthy[5] - abnormal[5]),
    ];

    return {
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      legend: {
        top: 0,
        right: 4,
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { fontSize: 11, color: '#64748b' },
      },
      grid: { left: 10, right: 12, top: 32, bottom: 8, containLabel: true },
      xAxis: {
        type: 'category',
        data: categories,
        axisLine: { lineStyle: { color: '#e2e8f0' } },
        axisTick: { show: false },
        axisLabel: { color: '#475569', fontSize: 11 },
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { color: '#f1f5f9', type: 'dashed' } },
        axisLabel: { color: '#94a3b8', fontSize: 11 },
      },
      series: [
        {
          name: '正常 / 在线',
          type: 'bar',
          stack: 'total',
          barMaxWidth: 26,
          itemStyle: { color: '#10b981', borderRadius: [0, 0, 0, 0] },
          data: healthy,
        },
        {
          name: '异常 / 离线',
          type: 'bar',
          stack: 'total',
          barMaxWidth: 26,
          itemStyle: { color: '#ef4444' },
          data: abnormal,
        },
        {
          name: '待配置 / 停用',
          type: 'bar',
          stack: 'total',
          barMaxWidth: 26,
          itemStyle: { color: '#cbd5e1', borderRadius: [4, 4, 0, 0] },
          data: standby,
        },
      ],
    };
  }, [
    serviceUp,
    serviceDown,
    services.length,
    dbActive,
    datasources,
    middleware,
    storage,
    compute,
    notifyReady,
    notifyChannels,
  ]);

  // 图表 3：任务执行状态环形分布
  const taskPieOption = useMemo<EChartOption>(() => {
    const counts = new Map<string, number>();
    for (const task of tasks) {
      counts.set(task.state, (counts.get(task.state) ?? 0) + 1);
    }
    const items = Object.entries(taskStateMeta)
      .map(([key, meta]) => ({
        name: meta.text,
        value: counts.get(key) ?? 0,
        itemStyle: { color: meta.hex },
      }))
      .filter((item) => item.value > 0);

    const hasData = items.length > 0;
    return {
      tooltip: {
        trigger: 'item',
        formatter: hasData ? '{b}：{c} 个 ({d}%)' : '暂无后台任务记录',
      },
      legend: {
        bottom: 0,
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { fontSize: 11, color: '#64748b' },
      },
      title: {
        text: String(tasks.length),
        subtext: '近 60 条任务',
        left: 'center',
        top: '36%',
        textStyle: { fontSize: 24, fontWeight: 700, color: '#0e2740' },
        subtextStyle: { fontSize: 11, color: '#94a3b8' },
      },
      series: [
        {
          type: 'pie',
          radius: ['56%', '76%'],
          center: ['50%', '45%'],
          avoidLabelOverlap: true,
          label: { show: false },
          itemStyle: { borderColor: '#fff', borderWidth: 2 },
          data: hasData
            ? items
            : [{ name: '暂无任务', value: 1, itemStyle: { color: '#e2e8f0' } }],
        },
      ],
    };
  }, [tasks]);

  // 图表 4：平台运维审计与后台任务活跃趋势（最近 12 小时双面积图）
  const activityTrendOption = useMemo<EChartOption>(() => {
    const now = new Date();
    now.setMinutes(0, 0, 0);
    const bucketKeys: string[] = [];
    const bucketLabels: string[] = [];
    const auditMap = new Map<string, number>();
    const taskMap = new Map<string, number>();

    for (let i = 11; i >= 0; i -= 1) {
      const slot = new Date(now.getTime() - i * 3600 * 1000);
      const key = `${slot.getFullYear()}-${slot.getMonth()}-${slot.getDate()}-${slot.getHours()}`;
      bucketKeys.push(key);
      bucketLabels.push(`${String(slot.getHours()).padStart(2, '0')}:00`);
      auditMap.set(key, 0);
      taskMap.set(key, 0);
    }

    for (const row of audits) {
      const d = parseTimestamp(row.created_at);
      if (!d) continue;
      const key = `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}-${d.getHours()}`;
      if (auditMap.has(key)) {
        auditMap.set(key, (auditMap.get(key) ?? 0) + 1);
      }
    }
    for (const row of tasks) {
      const d = parseTimestamp(row.created_at);
      if (!d) continue;
      const key = `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}-${d.getHours()}`;
      if (taskMap.has(key)) {
        taskMap.set(key, (taskMap.get(key) ?? 0) + 1);
      }
    }

    return {
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'cross', label: { backgroundColor: '#1677ff' } },
      },
      legend: {
        top: 0,
        right: 4,
        itemWidth: 12,
        itemHeight: 8,
        textStyle: { fontSize: 11, color: '#64748b' },
      },
      grid: { left: 10, right: 16, top: 32, bottom: 8, containLabel: true },
      xAxis: {
        type: 'category',
        boundaryGap: false,
        data: bucketLabels,
        axisLine: { lineStyle: { color: '#e2e8f0' } },
        axisTick: { show: false },
        axisLabel: { color: '#64748b', fontSize: 11 },
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { color: '#f1f5f9', type: 'dashed' } },
        axisLabel: { color: '#94a3b8', fontSize: 11 },
      },
      series: [
        {
          name: '审计变更事件',
          type: 'line',
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { width: 2.5, color: '#1677ff' },
          itemStyle: { color: '#1677ff' },
          areaStyle: {
            color: {
              type: 'linear',
              x: 0,
              y: 0,
              x2: 0,
              y2: 1,
              colorStops: [
                { offset: 0, color: 'rgba(22, 119, 255, 0.25)' },
                { offset: 1, color: 'rgba(22, 119, 255, 0.02)' },
              ],
            },
          },
          data: bucketKeys.map((k) => auditMap.get(k) ?? 0),
        },
        {
          name: '后台任务触发',
          type: 'line',
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { width: 2.5, color: '#10b981' },
          itemStyle: { color: '#10b981' },
          areaStyle: {
            color: {
              type: 'linear',
              x: 0,
              y: 0,
              x2: 0,
              y2: 1,
              colorStops: [
                { offset: 0, color: 'rgba(16, 185, 129, 0.22)' },
                { offset: 1, color: 'rgba(16, 185, 129, 0.02)' },
              ],
            },
          },
          data: bucketKeys.map((k) => taskMap.get(k) ?? 0),
        },
      ],
    };
  }, [audits, tasks]);

  // 图表 5：SLO 达标率对比（未配 SLO 时自动回退为各数据源引擎与服务接入分布）
  const sloOrEngineOption = useMemo<EChartOption>(() => {
    if (slos.length > 0) {
      const top = slos.slice(0, 6);
      return {
        tooltip: {
          trigger: 'axis',
          axisPointer: { type: 'shadow' },
          formatter: (params: unknown) => {
            const list = Array.isArray(params) ? params : [];
            if (!list.length) return '';
            const idx = (list[0] as { dataIndex?: number }).dataIndex ?? 0;
            const item = top[idx];
            return `${item.name}<br/>当前达标：<b>${item.attainment_percent ?? '—'}%</b><br/>目标 SLO：${item.target_percent ?? '—'}%<br/>剩余预算：${item.error_budget_remaining_percent ?? '—'}%`;
          },
        },
        legend: {
          top: 0,
          right: 4,
          itemWidth: 10,
          itemHeight: 10,
          textStyle: { fontSize: 11, color: '#64748b' },
        },
        grid: { left: 10, right: 18, top: 32, bottom: 8, containLabel: true },
        xAxis: {
          type: 'value',
          max: 100,
          axisLabel: { color: '#94a3b8', fontSize: 11, formatter: '{value}%' },
          splitLine: { lineStyle: { color: '#f1f5f9', type: 'dashed' } },
        },
        yAxis: {
          type: 'category',
          data: top.map((s) => s.name),
          axisLine: { lineStyle: { color: '#e2e8f0' } },
          axisTick: { show: false },
          axisLabel: { color: '#475569', fontSize: 11, width: 110, overflow: 'truncate' },
        },
        series: [
          {
            name: '当前达标率',
            type: 'bar',
            barMaxWidth: 14,
            itemStyle: {
              borderRadius: [0, 4, 4, 0],
              color: (p: { dataIndex: number }) => {
                const st = top[p.dataIndex]?.status;
                return st === 'BREACHED' ? '#ef4444' : st === 'AT_RISK' ? '#f59e0b' : '#10b981';
              },
            },
            data: top.map((s) => Number((s.attainment_percent ?? 0).toFixed(2))),
          },
          {
            name: '目标值',
            type: 'bar',
            barMaxWidth: 14,
            itemStyle: { color: '#cbd5e1', borderRadius: [0, 4, 4, 0] },
            data: top.map((s) => Number((s.target_percent ?? 99).toFixed(2))),
          },
        ],
      };
    }

    // 无 SLO 时展示平台 11 服务域接入覆盖与实例数
    const domainGroups = [
      { name: '网关与底座', codes: ['gateway', 'console-api', 'console-web', 'teaching-web'] },
      { name: '业务控制面', codes: ['iam', 'academic', 'lab', 'audit'] },
      { name: '计算调度面', codes: ['scheduler', 'provisioner', 'node-agent'] },
    ];
    const configuredCounts = domainGroups.map(
      (g) => services.filter((s) => g.codes.includes(s.code) && s.configured).length,
    );
    const upCounts = domainGroups.map(
      (g) => services.filter((s) => g.codes.includes(s.code) && s.state === 'UP').length,
    );
    const totalCounts = domainGroups.map((g) => g.codes.length);

    return {
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      legend: {
        top: 0,
        right: 4,
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { fontSize: 11, color: '#64748b' },
      },
      grid: { left: 10, right: 16, top: 32, bottom: 8, containLabel: true },
      xAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { color: '#f1f5f9', type: 'dashed' } },
        axisLabel: { color: '#94a3b8', fontSize: 11 },
      },
      yAxis: {
        type: 'category',
        data: domainGroups.map((g) => g.name),
        axisLine: { lineStyle: { color: '#e2e8f0' } },
        axisTick: { show: false },
        axisLabel: { color: '#475569', fontSize: 12 },
      },
      series: [
        {
          name: '规划服务数',
          type: 'bar',
          barMaxWidth: 14,
          itemStyle: { color: '#e2e8f0', borderRadius: [0, 4, 4, 0] },
          data: totalCounts,
        },
        {
          name: '已配置地址',
          type: 'bar',
          barMaxWidth: 14,
          itemStyle: { color: '#1677ff', borderRadius: [0, 4, 4, 0] },
          data: configuredCounts,
        },
        {
          name: '实时在线',
          type: 'bar',
          barMaxWidth: 14,
          itemStyle: { color: '#10b981', borderRadius: [0, 4, 4, 0] },
          data: upCounts,
        },
      ],
    };
  }, [slos, services]);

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
      width: 90,
      render: (_, row) => {
        const meta = taskStateMeta[row.state] ?? { color: 'default', text: row.state };
        return <Tag color={meta.color}>{meta.text}</Tag>;
      },
    },
    {
      title: '进度',
      width: 140,
      render: (_, row) => {
        const percent = row.progress_total
          ? Math.min(100, Math.round((row.progress_current / row.progress_total) * 100))
          : row.state === 'SUCCEEDED'
            ? 100
            : 0;
        return (
          <Space size={6}>
            <Progress percent={percent} size="small" showInfo={false} style={{ width: 68 }} />
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {row.progress_current}/{row.progress_total || '—'}
            </Typography.Text>
          </Space>
        );
      },
    },
    {
      title: '开始时间',
      dataIndex: 'created_at',
      width: 172,
      render: (value) => (
        <span style={{ whiteSpace: 'nowrap', fontVariantNumeric: 'tabular-nums' }}>
          {formatLocalTime(value as string)}
        </span>
      ),
    },
  ];

  const kpiItems = [
    {
      title: '服务项在线',
      value: `${serviceUp} / ${services.length}`,
      sub: `未配置 ${serviceUnconfigured} · 离线 ${serviceDown}`,
      percent: services.length ? Math.round((serviceUp / services.length) * 100) : 0,
      accent: '#1677ff',
      icon: <ApiOutlined />,
      path: '/services',
    },
    {
      title: '数据源引擎',
      value: datasources.length ? `${dbActive} / ${datasources.length}` : '0',
      sub: datasources.length ? `连通测试通过 ${dbTested}` : '待接入业务库',
      percent: datasources.length ? Math.round((dbActive / datasources.length) * 100) : 0,
      accent: '#10b981',
      icon: <DatabaseOutlined />,
      path: '/datasource',
    },
    {
      title: '基础与算力',
      value: infra.length ? `${infraUp} / ${infra.length}` : '0',
      sub: `中间件 ${middleware.length} · 存储 ${storage.length} · 算力 ${compute.length}`,
      percent: infra.length ? Math.round((infraUp / infra.length) * 100) : 0,
      accent: '#6366f1',
      icon: <CloudServerOutlined />,
      path: '/middleware',
    },
    {
      title: '活动告警',
      value: String(alertSummary?.firing ?? 0),
      sub: `严重 ${alertSummary?.critical ?? 0} · 24h 恢复 ${alertSummary?.resolved_24h ?? 0}`,
      percent: (alertSummary?.firing ?? 0) > 0 ? 100 : 0,
      accent: (alertSummary?.firing ?? 0) > 0 ? '#ef4444' : '#10b981',
      icon: <AlertOutlined />,
      path: '/alerts',
    },
    {
      title: 'SLO 达标',
      value: alertSummary?.slo?.total
        ? `${alertSummary.slo.healthy} / ${alertSummary.slo.total}`
        : `${slos.length}`,
      sub: alertSummary?.slo?.total
        ? `风险 ${alertSummary.slo.at_risk} · 违约 ${alertSummary.slo.breached}`
        : '点击配置 SLO 目标',
      percent: alertSummary?.slo?.total
        ? Math.round((alertSummary.slo.healthy / alertSummary.slo.total) * 100)
        : 0,
      accent: '#f59e0b',
      icon: <SafetyCertificateOutlined />,
      path: '/alerts',
    },
    {
      title: '宿主机磁盘',
      value: diskTotal > 0 ? `${diskUsedPct}%` : health?.status ?? '—',
      sub: diskTotal > 0 ? `可用 ${formatGiB(diskFree)} / ${formatGiB(diskTotal)}` : `Schema v${ping?.schema ?? '-'}`,
      percent: diskUsedPct,
      accent: diskUsedPct >= 85 ? '#ef4444' : '#0ea5e9',
      icon: <HddOutlined />,
      path: '/system-info',
    },
  ];

  return (
    <PageContainer
      className="lqedu-welcome-page"
      title="平台概览"
      subTitle={lastUpdated ? `更新于 ${lastUpdated}` : undefined}
      extra={[
        <Space key="auto" size={6}>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            自动刷新
          </Typography.Text>
          <Switch size="small" checked={autoRefresh} onChange={setAutoRefresh} />
        </Space>,
        <Button key="refresh" icon={<ReloadOutlined />} loading={loading} onClick={load}>
          刷新
        </Button>,
      ]}
    >
      {error && (
        <Alert
          style={{ marginBottom: 14 }}
          type="error"
          showIcon
          message="底座数据暂不可达"
          description={error}
        />
      )}

      {/* 顶部 6 项核心 KPI 卡片 */}
      <Row gutter={[12, 12]} style={{ marginBottom: 14 }}>
        {kpiItems.map((item) => (
          <Col key={item.title} xs={12} sm={8} xl={4}>
            <div
              className="lqedu-kpi-card"
              onClick={() => history.push(item.path)}
              style={{ borderTop: `3px solid ${item.accent}` }}
            >
              <div className="lqedu-kpi-head">
                <span className="lqedu-kpi-title">{item.title}</span>
                <span className="lqedu-kpi-icon" style={{ color: item.accent }}>
                  {item.icon}
                </span>
              </div>
              <div className="lqedu-kpi-val">{item.value}</div>
              <Progress
                percent={item.percent}
                size="small"
                showInfo={false}
                strokeColor={item.accent}
                trailColor="#f1f5f9"
                style={{ margin: '4px 0 6px' }}
              />
              <div className="lqedu-kpi-sub" title={item.sub}>
                {item.sub}
              </div>
            </div>
          </Col>
        ))}
      </Row>

      {/* 图表第一行：综合健康度仪表盘 + 全栈资源对比 + 任务状态分布 */}
      <Row gutter={[14, 14]} style={{ marginBottom: 14 }}>
        <Col xs={24} lg={7}>
          <ProCard
            title="系统综合健康度"
            extra={
              <Tag color={statusColor(health?.status ?? 'UNKNOWN')}>
                {health?.status ?? 'UNKNOWN'}
              </Tag>
            }
            bordered
            bodyStyle={{ padding: '8px 16px 14px' }}
          >
            <EChart option={healthGaugeOption} height={210} />
            <div className="lqedu-gauge-footer">
              <span>底座版本 v{ping?.version ?? '0.1.0'}</span>
              <span>Schema v{ping?.schema ?? '-'}</span>
              <span>系统表 {ping?.tables ?? 0} 张</span>
            </div>
          </ProCard>
        </Col>
        <Col xs={24} lg={10}>
          <ProCard
            title="全栈资源态势分布"
            extra={<Typography.Text type="secondary" style={{ fontSize: 12 }}>6 类核心资源实时状态</Typography.Text>}
            bordered
            bodyStyle={{ padding: '10px 16px 12px' }}
          >
            <EChart option={resourceBarOption} height={238} />
          </ProCard>
        </Col>
        <Col xs={24} lg={7}>
          <ProCard
            title="后台任务状态分布"
            extra={<a onClick={() => history.push('/tasks')}>任务中心</a>}
            bordered
            bodyStyle={{ padding: '10px 16px 12px' }}
          >
            <EChart option={taskPieOption} height={238} />
          </ProCard>
        </Col>
      </Row>

      {/* 图表第二行：12h 运维与任务活跃趋势 + SLO/服务域分层覆盖 */}
      <Row gutter={[14, 14]} style={{ marginBottom: 14 }}>
        <Col xs={24} lg={14}>
          <ProCard
            title="近 12 小时平台操作与任务趋势"
            extra={<a onClick={() => history.push('/audit')}>审计日志</a>}
            bordered
            bodyStyle={{ padding: '10px 16px 12px' }}
          >
            <EChart option={activityTrendOption} height={236} />
          </ProCard>
        </Col>
        <Col xs={24} lg={10}>
          <ProCard
            title={slos.length > 0 ? '服务 SLO 达标率对比' : '三层架构服务接入覆盖'}
            extra={
              <a onClick={() => history.push(slos.length > 0 ? '/alerts' : '/services')}>
                {slos.length > 0 ? '管理 SLO' : '管理服务项'}
              </a>
            }
            bordered
            bodyStyle={{ padding: '10px 16px 12px' }}
          >
            <EChart option={sloOrEngineOption} height={236} />
          </ProCard>
        </Col>
      </Row>

      {/* 底部明细行：11 项服务矩阵 & 探针 + 最新后台任务（等高对齐） */}
      <Row gutter={[14, 14]} align="stretch">
        <Col xs={24} xl={11} style={{ display: 'flex' }}>
          <ProCard
            className="lqedu-equal-card"
            title="核心服务实时矩阵"
            extra={
              <Space size={8}>
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  探针 {componentsUp}/{components.length || '—'} 正常
                </Typography.Text>
                <a onClick={() => history.push('/services')}>配置</a>
              </Space>
            }
            bordered
            bodyStyle={{
              flex: 1,
              display: 'flex',
              flexDirection: 'column',
              justifyContent: 'space-between',
              gap: 14,
              padding: '14px 16px',
            }}
          >
            <div className="lqedu-service-matrix">
              {services.map((svc) => {
                const badgeStatus =
                  svc.state === 'UP' ? 'success' : svc.state === 'DOWN' ? 'error' : 'default';
                return (
                  <Tooltip
                    key={svc.code}
                    title={`${svc.name} (${svc.code}:${svc.port}) · ${svc.last_note || (svc.configured ? svc.state : '未配置主机')}`}
                  >
                    <div
                      className="lqedu-service-tile"
                      onClick={() => history.push('/services')}
                    >
                      <Badge status={badgeStatus} />
                      <div className="lqedu-service-tile-info">
                        <span className="lqedu-service-tile-name">{svc.name}</span>
                        <span className="lqedu-service-tile-port">:{svc.port}</span>
                      </div>
                    </div>
                  </Tooltip>
                );
              })}
            </div>
            {components.length > 0 && (
              <div className="lqedu-health-grid">
                {components.map((component) => (
                  <div className="lqedu-health-chip" key={component.name}>
                    <Space size={4} style={{ minWidth: 0 }}>
                      <CheckCircleOutlined
                        style={{ color: component.status === 'UP' ? '#10b981' : '#ef4444' }}
                      />
                      <span className="lqedu-health-label">{component.label}</span>
                    </Space>
                    <Tag color={statusColor(component.status)}>{component.status}</Tag>
                  </div>
                ))}
              </div>
            )}
          </ProCard>
        </Col>

        <Col xs={24} xl={13} style={{ display: 'flex' }}>
          <ProCard
            className="lqedu-equal-card"
            title="最新后台任务流水"
            extra={<a onClick={() => history.push('/tasks')}>查看全部</a>}
            bordered
            bodyStyle={{ flex: 1, padding: '4px 8px 6px' }}
          >
            <ProTable<TaskRow>
              rowKey="id"
              search={false}
              pagination={false}
              options={false}
              size="small"
              dataSource={tasks.slice(0, 8)}
              columns={taskColumns}
              locale={{ emptyText: '暂无后台任务记录' }}
            />
          </ProCard>
        </Col>
      </Row>
    </PageContainer>
  );
}
