import {
  CheckCircleOutlined,
  ClockCircleOutlined,
  CloseCircleOutlined,
  LoadingOutlined,
  PauseCircleOutlined,
  StopOutlined,
} from '@ant-design/icons';
import { Descriptions, Drawer, Progress, Tag, Typography } from 'antd';
import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { formatLocalTime } from '@/utils/time';
import { getTask, type TaskRow } from '@/services/platform';
import TaskActions from '@/components/TaskActions';
import TaskStreamStatus from '@/components/TaskStreamStatus';
import { useTaskStream } from '@/hooks/useTaskStream';

export const TASK_STATE_META: Record<string, { color: string; text: string; icon: ReactNode }> = {
  QUEUED: { color: 'default', text: '排队中', icon: <ClockCircleOutlined /> },
  RUNNING: { color: 'processing', text: '执行中', icon: <LoadingOutlined /> },
  PAUSED: { color: 'warning', text: '已暂停', icon: <PauseCircleOutlined /> },
  BLOCKED: { color: 'warning', text: '已阻塞', icon: <StopOutlined /> },
  SUCCEEDED: { color: 'success', text: '成功', icon: <CheckCircleOutlined /> },
  FAILED: { color: 'error', text: '失败', icon: <CloseCircleOutlined /> },
  CANCELED: { color: 'default', text: '已取消', icon: <CloseCircleOutlined /> },
};

export const TASK_TYPE_LABELS: Record<string, string> = {
  SERVICE_PROBE: '服务探测',
  DATASOURCE_PROBE: '数据源探测',
  SERVICE_DATASOURCE_PROVISION: '服务数据源注册',
  MIGRATE_DATASOURCE: '数据迁移',
  BACKUP_SYSDB: '底座备份',
  PROBE_NODES: '节点探测',
};

export function taskStateMeta(state: string) {
  return TASK_STATE_META[state] ?? { color: 'default', text: state || '未知', icon: <ClockCircleOutlined /> };
}

export function taskPercent(task: TaskRow) {
  if (!task.progress_total) return task.state === 'SUCCEEDED' ? 100 : 0;
  return Math.max(
    0,
    Math.min(100, Math.round((task.progress_current / task.progress_total) * 100)),
  );
}

function parseTaskTime(value?: string | null) {
  if (!value) return undefined;
  const hasZone = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const normalized = hasZone
    ? value
    : `${value.includes('T') ? value : value.replace(' ', 'T')}Z`;
  const date = new Date(normalized);
  return Number.isNaN(date.getTime()) ? undefined : date;
}

export function formatTaskDuration(task: TaskRow) {
  const start = parseTaskTime(task.started_at || task.created_at);
  if (!start) return '—';
  const end = task.finished_at
    ? parseTaskTime(task.finished_at)
    : task.state === 'RUNNING'
      ? new Date()
      : undefined;
  if (!end) return '—';
  const elapsed = Math.max(0, end.getTime() - start.getTime());
  if (elapsed < 1000) return `${elapsed}ms`;
  const seconds = Math.round(elapsed / 1000);
  if (seconds < 60) return `${seconds}s`;
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  if (minutes < 60) return rest ? `${minutes}m ${rest}s` : `${minutes}m`;
  const hours = Math.floor(minutes / 60);
  const minuteRest = minutes % 60;
  return minuteRest ? `${hours}h ${minuteRest}m` : `${hours}h`;
}

function prettyPayload(raw?: string) {
  if (!raw) return '';
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return raw;
  }
}

interface TaskDetailDrawerProps {
  task?: TaskRow;
  open: boolean;
  onClose: () => void;
  onTaskChanged?: () => void;
}

export default function TaskDetailDrawer({
  task,
  open,
  onClose,
  onTaskChanged,
}: TaskDetailDrawerProps) {
  const [detail, setDetail] = useState<TaskRow>();
  const taskId = task?.id;
  const refreshTimer = useRef<number>();

  useEffect(() => {
    if (open) {
      setDetail(task);
    } else {
      setDetail(undefined);
    }
  }, [open, taskId]);

  useEffect(() => {
    if (!open || !task) return;
    setDetail((previous) =>
      previous?.id === task.id ? { ...previous, ...task } : task,
    );
  }, [open, task]);

  const refreshDetail = useCallback(() => {
    if (!taskId) return;
    getTask(taskId).then(setDetail).catch(() => undefined);
  }, [taskId]);

  useEffect(() => {
    if (!open || !taskId) return undefined;
    refreshDetail();
    const timer = window.setInterval(refreshDetail, 5000);
    return () => window.clearInterval(timer);
  }, [open, taskId, refreshDetail]);

  const streamState = useTaskStream((event) => {
    if (!taskId || event.taskId !== taskId) return;
    if (refreshTimer.current) {
      window.clearTimeout(refreshTimer.current);
    }
    refreshTimer.current = window.setTimeout(() => {
      refreshTimer.current = undefined;
      refreshDetail();
    }, 120);
  }, open && Boolean(taskId));

  useEffect(
    () => () => {
      if (refreshTimer.current) {
        window.clearTimeout(refreshTimer.current);
      }
    },
    [],
  );

  const current = detail ?? task;
  const meta = current ? taskStateMeta(current.state) : undefined;

  return (
    <Drawer
      title="任务详情"
      width={480}
      open={open}
      onClose={onClose}
      destroyOnHidden
      extra={taskId ? <TaskStreamStatus state={streamState} /> : null}
    >
      {current && meta ? (
        <>
          <Descriptions column={1} size="small" bordered>
            <Descriptions.Item label="任务 ID">
              <Typography.Text copyable>{current.id}</Typography.Text>
            </Descriptions.Item>
            <Descriptions.Item label="任务名称">
              {current.title || current.type}
            </Descriptions.Item>
            <Descriptions.Item label="任务类型">
              {TASK_TYPE_LABELS[current.type] ?? current.type}
            </Descriptions.Item>
            <Descriptions.Item label="状态">
              <Tag color={meta.color} icon={meta.icon}>
                {meta.text}
              </Tag>
            </Descriptions.Item>
            <Descriptions.Item label="创建时间">
              {formatLocalTime(current.created_at)}
            </Descriptions.Item>
            <Descriptions.Item label="开始时间">
              {current.started_at ? formatLocalTime(current.started_at) : '未开始'}
            </Descriptions.Item>
            <Descriptions.Item label="结束时间">
              {current.finished_at ? formatLocalTime(current.finished_at) : '—'}
            </Descriptions.Item>
            <Descriptions.Item label="耗时">
              {formatTaskDuration(current)}
            </Descriptions.Item>
            {current.attempts !== undefined && (
              <Descriptions.Item label="执行次数">
                {current.attempts} / {current.max_attempts ?? 3}
              </Descriptions.Item>
            )}
            {current.queue_code && (
              <Descriptions.Item label="任务队列">{current.queue_code}</Descriptions.Item>
            )}
            <Descriptions.Item label="执行内容">
              <Typography.Paragraph style={{ marginBottom: 0, whiteSpace: 'pre-wrap' }}>
                {current.message || '—'}
              </Typography.Paragraph>
            </Descriptions.Item>
            {current.payload_json && (
              <Descriptions.Item label="请求载荷">
                <pre
                  style={{
                    margin: 0,
                    maxHeight: 180,
                    overflow: 'auto',
                    whiteSpace: 'pre-wrap',
                    wordBreak: 'break-all',
                    fontSize: 12,
                  }}
                >
                  {prettyPayload(current.payload_json)}
                </pre>
              </Descriptions.Item>
            )}
            {current.error_detail && (
              <Descriptions.Item label="错误">
                <Typography.Text type="danger" style={{ whiteSpace: 'pre-wrap' }}>
                  {current.error_detail}
                </Typography.Text>
              </Descriptions.Item>
            )}
          </Descriptions>
          <div style={{ marginTop: 20 }}>
            <Typography.Text strong>任务操作</Typography.Text>
            <div style={{ marginTop: 8 }}>
              <TaskActions
                task={current}
                onChanged={(updated) => {
                  setDetail(updated);
                  onTaskChanged?.();
                }}
                onRefresh={onTaskChanged}
                showEmpty
              />
            </div>
          </div>
          <div style={{ marginTop: 24 }}>
            <Typography.Text type="secondary">执行进度</Typography.Text>
            <Progress
              percent={taskPercent(current)}
              status={current.state === 'FAILED' ? 'exception' : undefined}
            />
          </div>
        </>
      ) : null}
    </Drawer>
  );
}