import {
  CaretDownOutlined,
  CaretUpOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  ClockCircleOutlined,
  LoadingOutlined,
  ReloadOutlined,
} from '@ant-design/icons';
import { Button, Descriptions, Drawer, Empty, Progress, Tag, Typography } from 'antd';
import { useCallback, useEffect, useRef, useState, type MouseEvent, type ReactNode } from 'react';
import { formatLocalTime } from '@/utils/time';
import { getTask, listTasks, type TaskRow } from '@/services/platform';

const stateMeta: Record<string, { color: string; text: string; icon: ReactNode }> = {
  QUEUED: { color: 'default', text: '排队中', icon: <ClockCircleOutlined /> },
  RUNNING: { color: 'processing', text: '执行中', icon: <LoadingOutlined /> },
  SUCCEEDED: { color: 'success', text: '成功', icon: <CheckCircleOutlined /> },
  FAILED: { color: 'error', text: '失败', icon: <CloseCircleOutlined /> },
  CANCELED: { color: 'default', text: '已取消', icon: <CloseCircleOutlined /> },
};

function percent(task: TaskRow) {
  if (!task.progress_total) return task.state === 'SUCCEEDED' ? 100 : 0;
  return Math.min(100, Math.round((task.progress_current / task.progress_total) * 100));
}

export default function TaskPanel() {
  const [tasks, setTasks] = useState<TaskRow[]>([]);
  const [height, setHeight] = useState(230);
  const [panelLeft, setPanelLeft] = useState(256);
  const [collapsed, setCollapsed] = useState(false);
  const [detail, setDetail] = useState<TaskRow>();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const drag = useRef<{ startY: number; startHeight: number }>();

  const load = useCallback(() => {
    listTasks(30)
      .then(setTasks)
      .catch(() => undefined);
  }, []);

  useEffect(() => {
    load();
    const timer = window.setInterval(load, 2000);
    return () => window.clearInterval(timer);
  }, [load]);

  useEffect(() => {
    const update = () => {
      const sider = document.querySelector<HTMLElement>('.ant-pro-sider');
      setPanelLeft(sider ? Math.max(0, sider.getBoundingClientRect().width) : 0);
    };
    update();
    const retry = window.setTimeout(update, 300);
    const sider = document.querySelector<HTMLElement>('.ant-pro-sider');
    const observer = new ResizeObserver(update);
    if (sider) observer.observe(sider);
    window.addEventListener('resize', update);
    return () => {
      window.clearTimeout(retry);
      observer.disconnect();
      window.removeEventListener('resize', update);
    };
  }, []);

  useEffect(() => {
    if (!detail) return;
    const timer = window.setInterval(() => {
      getTask(detail.id).then(setDetail).catch(() => undefined);
    }, 1500);
    return () => window.clearInterval(timer);
  }, [detail?.id]);

  const startDrag = (event: MouseEvent<HTMLDivElement>) => {
    event.preventDefault();
    drag.current = { startY: event.clientY, startHeight: height };
    const move = (e: MouseEvent) => {
      if (!drag.current) return;
      const next = drag.current.startHeight + (drag.current.startY - e.clientY);
      setHeight(Math.max(160, Math.min(520, next)));
    };
    const up = () => {
      drag.current = undefined;
      document.removeEventListener('mousemove', move);
      document.removeEventListener('mouseup', up);
    };
    document.addEventListener('mousemove', move);
    document.addEventListener('mouseup', up);
  };

  const openDetail = (task: TaskRow) => {
    setDetail(task);
    setDrawerOpen(true);
  };

  const panelHeight = collapsed ? 42 : height;

  return (
    <>
      <div
        className="lqedu-task-panel"
        style={{
          position: 'fixed',
          left: panelLeft,
          right: 0,
          bottom: 0,
          height: panelHeight,
          background: '#fff',
          borderTop: '1px solid #e8edf3',
          boxShadow: '0 -2px 8px rgba(15, 35, 65, 0.04)',
          zIndex: 90,
          display: 'flex',
          flexDirection: 'column',
          transition: collapsed ? 'height .18s ease' : 'left .2s ease',
        }}
      >
        <div
          onMouseDown={collapsed ? undefined : startDrag}
          style={{
            height: 5,
            cursor: collapsed ? 'default' : 'ns-resize',
            background: 'linear-gradient(90deg, transparent, #dbe4ee, transparent)',
          }}
        />
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: 10,
            padding: '0 16px',
            height: 37,
            borderBottom: collapsed ? 'none' : '1px solid #f0f3f7',
          }}
        >
          <Typography.Text strong>任务</Typography.Text>
          <Tag bordered={false}>{tasks.length}</Tag>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            每 2 秒刷新
          </Typography.Text>
          <div style={{ flex: 1 }} />
          <Button type="text" size="small" icon={<ReloadOutlined />} onClick={load}>
            刷新
          </Button>
          <Button
            type="text"
            size="small"
            icon={collapsed ? <CaretUpOutlined /> : <CaretDownOutlined />}
            onClick={() => setCollapsed((value) => !value)}
          >
            {collapsed ? '展开' : '收起'}
          </Button>
        </div>

        {!collapsed && (
          <div style={{ flex: 1, overflow: 'auto', padding: '4px 16px 12px' }}>
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'minmax(240px, 1fr) 100px 190px 150px',
                gap: 12,
                padding: '6px 8px',
                color: '#8c98a8',
                fontSize: 12,
              }}
            >
              <span>任务名称</span>
              <span>状态</span>
              <span>进度</span>
              <span>开始时间</span>
            </div>
            {tasks.length === 0 ? (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无任务" />
            ) : (
              tasks.map((task) => {
                const meta = stateMeta[task.state] ?? stateMeta.QUEUED;
                return (
                  <div
                    key={task.id}
                    onClick={() => openDetail(task)}
                    style={{
                      display: 'grid',
                      gridTemplateColumns: 'minmax(240px, 1fr) 100px 190px 150px',
                      gap: 12,
                      alignItems: 'center',
                      padding: '8px',
                      borderRadius: 8,
                      cursor: 'pointer',
                    }}
                    onMouseEnter={(e) => {
                      e.currentTarget.style.background = '#f5f8fc';
                    }}
                    onMouseLeave={(e) => {
                      e.currentTarget.style.background = 'transparent';
                    }}
                  >
                    <Typography.Text ellipsis title={task.title || task.type}>
                      {task.title || task.type}
                    </Typography.Text>
                    <Tag color={meta.color} icon={meta.icon}>
                      {meta.text}
                    </Tag>
                    <Progress
                      percent={percent(task)}
                      size="small"
                      status={task.state === 'FAILED' ? 'exception' : undefined}
                    />
                    <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                      {formatLocalTime(task.started_at || task.created_at)}
                    </Typography.Text>
                  </div>
                );
              })
            )}
          </div>
        )}
      </div>

      <Drawer
        title="任务详情"
        width={480}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        destroyOnHidden
      >
        {detail && (
          <>
            <Descriptions column={1} size="small" bordered>
              <Descriptions.Item label="任务 ID">
                <Typography.Text copyable>{detail.id}</Typography.Text>
              </Descriptions.Item>
              <Descriptions.Item label="任务名称">{detail.title || detail.type}</Descriptions.Item>
              <Descriptions.Item label="状态">
                <Tag color={(stateMeta[detail.state] ?? stateMeta.QUEUED).color}>
                  {(stateMeta[detail.state] ?? stateMeta.QUEUED).text}
                </Tag>
              </Descriptions.Item>
              <Descriptions.Item label="执行内容">
                {detail.message || detail.payload_json || '—'}
              </Descriptions.Item>
              <Descriptions.Item label="开始时间">{detail.started_at ? formatLocalTime(detail.started_at) : '未开始'}</Descriptions.Item>
              <Descriptions.Item label="结束时间">{detail.finished_at ? formatLocalTime(detail.finished_at) : '—'}</Descriptions.Item>
              {detail.error_detail && (
                <Descriptions.Item label="错误">{detail.error_detail}</Descriptions.Item>
              )}
            </Descriptions>
            <div style={{ marginTop: 24 }}>
              <Typography.Text type="secondary">执行进度</Typography.Text>
              <Progress
                percent={percent(detail)}
                status={detail.state === 'FAILED' ? 'exception' : undefined}
              />
            </div>
          </>
        )}
      </Drawer>
    </>
  );
}