import { ReloadOutlined, SearchOutlined } from '@ant-design/icons';
import { PageContainer, ProTable, type ProColumns } from '@ant-design/pro-components';
import {
  Button,
  Card,
  Col,
  Empty,
  Input,
  InputNumber,
  Progress,
  Row,
  Segmented,
  Space,
  Statistic,
  Switch,
  Table,
  Tabs,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import TaskActions from '@/components/TaskActions';
import TaskStreamStatus from '@/components/TaskStreamStatus';
import TaskDetailDrawer, {
  TASK_TYPE_LABELS,
  formatTaskDuration,
  taskPercent,
  taskStateMeta,
} from '@/components/TaskDetailDrawer';
import { useTaskStream } from '@/hooks/useTaskStream';
import {
  listTaskQueues,
  listTasks,
  updateTaskQueue,
  type TaskQueueRow,
  type TaskRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

const FILTERS = [
  { label: '全部', value: 'ALL' },
  { label: '执行中', value: 'RUNNING' },
  { label: '排队中', value: 'QUEUED' },
  { label: '已暂停', value: 'PAUSED' },
  { label: '已阻塞', value: 'BLOCKED' },
  { label: '失败', value: 'FAILED' },
  { label: '成功', value: 'SUCCEEDED' },
  { label: '已取消', value: 'CANCELED' },
];

export default function Tasks() {
  const [tasks, setTasks] = useState<TaskRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [stateFilter, setStateFilter] = useState('ALL');
  const [keyword, setKeyword] = useState('');
  const [lastUpdated, setLastUpdated] = useState<Date>();
  const [detail, setDetail] = useState<TaskRow>();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [queues, setQueues] = useState<TaskQueueRow[]>([]);
  const [queueSaving, setQueueSaving] = useState<string>();
  const refreshTimer = useRef<number>();

  const loadQueues = useCallback(async () => {
    try {
      setQueues(await listTaskQueues());
    } catch {
      // ignore background error
    }
  }, []);

  const load = useCallback(async (silent = false) => {
    if (!silent) setLoading(true);
    try {
      const [data, queueList] = await Promise.all([listTasks(100), listTaskQueues()]);
      setTasks(data);
      setQueues(queueList);
      setLastUpdated(new Date());
    } catch (error) {
      if (!silent) {
        message.error(`任务列表加载失败：${(error as Error).message}`);
      }
    } finally {
      if (!silent) setLoading(false);
    }
  }, []);

  const scheduleRefresh = useCallback(() => {
    if (refreshTimer.current) {
      window.clearTimeout(refreshTimer.current);
    }
    refreshTimer.current = window.setTimeout(() => {
      refreshTimer.current = undefined;
      load(true);
    }, 120);
  }, [load]);

  const streamState = useTaskStream(scheduleRefresh);

  useEffect(() => {
    load();
    const timer = window.setInterval(() => load(true), 5000);
    return () => {
      window.clearInterval(timer);
      if (refreshTimer.current) {
        window.clearTimeout(refreshTimer.current);
      }
    };
  }, [load]);

  const counts = useMemo(
    () =>
      tasks.reduce(
        (result, task) => {
          result.ALL += 1;
          if (task.state === 'RUNNING') result.RUNNING += 1;
          if (task.state === 'QUEUED') result.QUEUED += 1;
          if (task.state === 'PAUSED') result.PAUSED += 1;
          if (task.state === 'BLOCKED') result.BLOCKED += 1;
          if (task.state === 'FAILED') result.FAILED += 1;
          if (task.state === 'SUCCEEDED') result.SUCCEEDED += 1;
          if (task.state === 'CANCELED') result.CANCELED += 1;
          return result;
        },
        {
          ALL: 0,
          RUNNING: 0,
          QUEUED: 0,
          PAUSED: 0,
          BLOCKED: 0,
          FAILED: 0,
          SUCCEEDED: 0,
          CANCELED: 0,
        },
      ),
    [tasks],
  );

  const filtered = useMemo(() => {
    const needle = keyword.trim().toLowerCase();
    return tasks.filter((task) => {
      if (stateFilter !== 'ALL' && task.state !== stateFilter) return false;
      if (!needle) return true;
      return [task.title, task.type, task.message, task.error_detail]
        .filter(Boolean)
        .some((value) => String(value).toLowerCase().includes(needle));
    });
  }, [keyword, stateFilter, tasks]);

  const openDetail = (task: TaskRow) => {
    setDetail(task);
    setDrawerOpen(true);
  };

  const columns: ProColumns<TaskRow>[] = [
    {
      title: '任务名称',
      dataIndex: 'title',
      width: 260,
      render: (_, task) => (
        <span>
          <Typography.Text strong ellipsis style={{ maxWidth: 260 }}>
            {task.title || TASK_TYPE_LABELS[task.type] || task.type}
          </Typography.Text>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>
            {TASK_TYPE_LABELS[task.type] ?? task.type}
          </div>
        </span>
      ),
    },
    {
      title: '状态',
      dataIndex: 'state',
      width: 92,
      render: (_, task) => {
        const meta = taskStateMeta(task.state);
        return (
          <Tag color={meta.color} icon={meta.icon}>
            {meta.text}
          </Tag>
        );
      },
    },
    {
      title: '进度',
      dataIndex: 'progress_current',
      width: 140,
      render: (_, task) => (
        <Progress
          percent={taskPercent(task)}
          size="small"
          status={task.state === 'FAILED' ? 'exception' : undefined}
        />
      ),
    },
    {
      title: '开始时间 / 耗时',
      dataIndex: 'started_at',
      width: 160,
      render: (_, task) => (
        <div>
          <Typography.Text type="secondary">
            {formatLocalTime(task.started_at || task.created_at)}
          </Typography.Text>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>{formatTaskDuration(task)}</div>
        </div>
      ),
    },
    {
      title: '结果 / 备注',
      dataIndex: 'message',
      width: 240,
      ellipsis: true,
      render: (_, task) => {
        const text = task.error_detail || task.message || '—';
        return (
          <Typography.Text
            type={task.error_detail ? 'danger' : undefined}
            ellipsis={{ tooltip: text }}
            style={{ maxWidth: 280 }}
          >
            {text}
          </Typography.Text>
        );
      },
    },
    {
      title: '操作',
      valueType: 'option',
      width: 190,
      render: (_, task) => (
        <div
          style={{ display: 'flex', alignItems: 'center', gap: 4 }}
          onClick={(event) => event.stopPropagation()}
        >
          <TaskActions
            task={task}
            mode="links"
            onChanged={() => load(true)}
            onRefresh={() => load(true)}
          />
          <Button type="link" size="small" style={{ paddingInline: 4 }} onClick={() => openDetail(task)}>
            详情
          </Button>
        </div>
      ),
    },
  ];

  const filterOptions = FILTERS.map((filter) => ({
    ...filter,
    label: `${filter.label} ${counts[filter.value as keyof typeof counts]}`,
  }));

  return (
    <PageContainer
      title="任务中心"
      subTitle="查看并控制服务探测、数据源探测、自动迁移等后台任务及队列并发度（UI-14 / UI-15）"
    >
      <Tabs
        items={[
          {
            key: 'tasks',
            label: `任务记录 (${counts.ALL}) (UI-14)`,
            children: (
              <>
                <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
                  {[
                    { label: '任务总数', value: counts.ALL, color: undefined },
                    { label: '执行中', value: counts.RUNNING, color: '#1677ff' },
                    { label: '排队中', value: counts.QUEUED, color: '#8c8c8c' },
                    { label: '成功', value: counts.SUCCEEDED, color: '#389e0d' },
                    { label: '失败', value: counts.FAILED, color: '#cf1322' },
                  ].map((item) => (
                    <Col key={item.label} flex="1 1 160px">
                      <Card size="small">
                        <Statistic
                          title={item.label}
                          value={item.value}
                          valueStyle={item.color ? { color: item.color } : undefined}
                        />
                      </Card>
                    </Col>
                  ))}
                </Row>

                <div
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    flexWrap: 'wrap',
                    marginBottom: 12,
                  }}
                >
                  <Segmented
                    options={filterOptions}
                    value={stateFilter}
                    onChange={(value) => setStateFilter(String(value))}
                  />
                  <div style={{ flex: 1 }} />
                  <TaskStreamStatus state={streamState} />
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    {lastUpdated
                      ? `最近刷新 ${lastUpdated.toLocaleTimeString('zh-CN', { hour12: false })}`
                      : '尚未刷新'}
                  </Typography.Text>
                </div>

                <ProTable<TaskRow>
                  rowKey="id"
                  search={false}
                  options={false}
                  columns={columns}
                  dataSource={filtered}
                  loading={loading}
                  scroll={{ x: 1085 }}
                  pagination={{
                    pageSize: 10,
                    showSizeChanger: false,
                    showTotal: (total) => `共 ${total} 条`,
                  }}
                  headerTitle={
                    <Space>
                      <Typography.Text strong>任务记录</Typography.Text>
                      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                        最近 100 条
                      </Typography.Text>
                    </Space>
                  }
                  toolBarRender={() => [
                    <Input
                      key="search"
                      allowClear
                      prefix={<SearchOutlined />}
                      placeholder="搜索任务名称、类型或结果"
                      style={{ width: 300 }}
                      value={keyword}
                      onChange={(event) => setKeyword(event.target.value)}
                    />,
                    <Button key="refresh" icon={<ReloadOutlined />} onClick={() => load()}>
                      刷新
                    </Button>,
                  ]}
                  locale={{
                    emptyText: (
                      <Empty
                        image={Empty.PRESENTED_IMAGE_SIMPLE}
                        description={
                          keyword || stateFilter !== 'ALL'
                            ? '没有符合筛选条件的任务'
                            : '暂无任务；服务或数据源探测完成后会显示在这里'
                        }
                      >
                        <Button size="small" onClick={() => load()}>
                          刷新
                        </Button>
                      </Empty>
                    ),
                  }}
                  onRow={(task) => ({
                    onClick: () => openDetail(task),
                    style: { cursor: 'pointer' },
                  })}
                />
              </>
            ),
          },
          {
            key: 'queues',
            label: `队列配置 (${queues.length}) (UI-15)`,
            children: (
              <Card
                size="small"
                title="后台任务队列并发度与启停控制"
                extra={
                  <Button icon={<ReloadOutlined />} onClick={loadQueues}>
                    刷新
                  </Button>
                }
              >
                <Table<TaskQueueRow>
                  rowKey="code"
                  size="small"
                  pagination={false}
                  dataSource={queues}
                  columns={[
                    {
                      title: '队列编码',
                      dataIndex: 'code',
                      width: 140,
                      render: (v) => <Tag color="blue">{v}</Tag>,
                    },
                    {
                      title: '并发度 (1-32)',
                      dataIndex: 'concurrency',
                      width: 160,
                      render: (val, row) => (
                        <InputNumber
                          min={1}
                          max={32}
                          value={val}
                          disabled={queueSaving === row.code}
                          onChange={async (next) => {
                            if (!next) return;
                            setQueueSaving(row.code);
                            try {
                              await updateTaskQueue(row.code, { concurrency: Number(next) });
                              message.success(`队列 ${row.code} 并发度已更新为 ${next}`);
                              loadQueues();
                            } catch (e) {
                              message.error((e as Error).message);
                            } finally {
                              setQueueSaving(undefined);
                            }
                          }}
                        />
                      ),
                    },
                    {
                      title: '启用队列',
                      width: 110,
                      render: (_, row) => (
                        <Switch
                          checked={row.enabled === 1}
                          loading={queueSaving === row.code}
                          onChange={async (checked) => {
                            setQueueSaving(row.code);
                            try {
                              await updateTaskQueue(row.code, { enabled: checked });
                              message.success(`队列 ${row.code} 已${checked ? '启用' : '停用'}`);
                              loadQueues();
                            } catch (e) {
                              message.error((e as Error).message);
                            } finally {
                              setQueueSaving(undefined);
                            }
                          }}
                        />
                      ),
                    },
                    {
                      title: '暂停调度',
                      width: 110,
                      render: (_, row) => (
                        <Switch
                          checked={row.paused === 1}
                          loading={queueSaving === row.code}
                          onChange={async (checked) => {
                            setQueueSaving(row.code);
                            try {
                              await updateTaskQueue(row.code, { paused: checked });
                              message.success(`队列 ${row.code} 已${checked ? '暂停' : '恢复'}调度`);
                              loadQueues();
                            } catch (e) {
                              message.error((e as Error).message);
                            } finally {
                              setQueueSaving(undefined);
                            }
                          }}
                        />
                      ),
                    },
                    { title: '排队中', dataIndex: 'queued_count', width: 90 },
                    { title: '执行中', dataIndex: 'running_count', width: 90 },
                    { title: '已暂停', dataIndex: 'paused_count', width: 90 },
                    { title: '已阻塞', dataIndex: 'blocked_count', width: 90 },
                    {
                      title: '更新时间',
                      dataIndex: 'updated_at',
                      width: 165,
                      render: (v) => formatLocalTime(v),
                    },
                  ]}
                />
              </Card>
            ),
          },
        ]}
      />

      <TaskDetailDrawer
        task={detail}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        onTaskChanged={() => load(true)}
      />
    </PageContainer>
  );
}