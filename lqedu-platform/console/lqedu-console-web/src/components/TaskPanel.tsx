import { CaretDownOutlined, CaretUpOutlined, ReloadOutlined } from '@ant-design/icons';
import { Button, Empty, Progress, Tag, Typography } from 'antd';
import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type MouseEvent as ReactMouseEvent,
} from 'react';
import TaskDetailDrawer, {
  taskPercent,
  taskStateMeta,
} from '@/components/TaskDetailDrawer';
import TaskStreamStatus from '@/components/TaskStreamStatus';
import { useTaskStream } from '@/hooks/useTaskStream';
import { formatLocalTime } from '@/utils/time';
import { listTasks, type TaskRow } from '@/services/platform';

export default function TaskPanel({
  defaultCollapsed = true,
  onHeightChange,
}: {
  defaultCollapsed?: boolean;
  onHeightChange?: (height: number) => void;
}) {
  const [tasks, setTasks] = useState<TaskRow[]>([]);
  const [height, setHeight] = useState(210);
  const [panelLeft, setPanelLeft] = useState(256);
  const [collapsed, setCollapsed] = useState(defaultCollapsed);
  const [detail, setDetail] = useState<TaskRow>();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const drag = useRef<{ startY: number; startHeight: number }>();
  const refreshTimer = useRef<number>();

  const load = useCallback(() => {
    listTasks(30)
      .then(setTasks)
      .catch(() => undefined);
  }, []);

  const scheduleRefresh = useCallback(() => {
    if (refreshTimer.current) {
      window.clearTimeout(refreshTimer.current);
    }
    refreshTimer.current = window.setTimeout(() => {
      refreshTimer.current = undefined;
      load();
    }, 120);
  }, [load]);

  const streamState = useTaskStream(scheduleRefresh);

  useEffect(() => {
    load();
    const timer = window.setInterval(load, 5000);
    return () => {
      window.clearInterval(timer);
      if (refreshTimer.current) {
        window.clearTimeout(refreshTimer.current);
      }
    };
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

  const startDrag = (event: ReactMouseEvent<HTMLDivElement>) => {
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

  const panelHeight = collapsed ? 36 : height;

  useEffect(() => {
    onHeightChange?.(panelHeight);
  }, [onHeightChange, panelHeight]);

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
            height: 4,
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
            height: 32,
            borderBottom: collapsed ? 'none' : '1px solid #f0f3f7',
          }}
        >
          <Typography.Text strong>任务</Typography.Text>
          <Tag bordered={false}>{tasks.length}</Tag>
          <TaskStreamStatus state={streamState} />
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            5 秒兜底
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
                const meta = taskStateMeta(task.state);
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
                      percent={taskPercent(task)}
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

      <TaskDetailDrawer
        task={detail}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        onTaskChanged={load}
      />
    </>
  );
}