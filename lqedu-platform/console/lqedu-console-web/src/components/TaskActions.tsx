import { Button, Modal, Space, Tooltip, Typography, message } from 'antd';
import { useState } from 'react';
import {
  ApiRequestError,
  runTaskAction,
  type TaskAction,
  type TaskRow,
} from '@/services/platform';

interface ActionSpec {
  key: TaskAction;
  label: string;
  states: string[];
  danger?: boolean;
  confirmTitle?: string;
  confirmContent?: string;
}

const ACTIONS: ActionSpec[] = [
  { key: 'start', label: '开始', states: ['QUEUED'] },
  { key: 'pause', label: '暂停', states: ['RUNNING'] },
  { key: 'resume', label: '继续', states: ['PAUSED'] },
  { key: 'unblock', label: '解除禁止', states: ['BLOCKED'] },
  { key: 'retry', label: '重试', states: ['FAILED'] },
  {
    key: 'block',
    label: '禁止',
    states: ['QUEUED', 'RUNNING', 'PAUSED'],
    danger: true,
    confirmTitle: '禁止执行该任务？',
    confirmContent: '禁止后任务将停止调度；执行中的任务会在当前落点停止，可后续解除禁止。',
  },
  {
    key: 'cancel',
    label: '取消',
    states: ['QUEUED', 'RUNNING', 'PAUSED', 'BLOCKED'],
    danger: true,
    confirmTitle: '取消该任务？',
    confirmContent: '取消后任务不可恢复，已产生的任务事件仍会保留。',
  },
];

interface TaskActionsProps {
  task: TaskRow;
  mode?: 'links' | 'buttons';
  onChanged?: (task: TaskRow) => void;
  onRefresh?: () => void;
  showEmpty?: boolean;
}

export default function TaskActions({
  task,
  mode = 'buttons',
  onChanged,
  onRefresh,
  showEmpty = false,
}: TaskActionsProps) {
  const [loading, setLoading] = useState<TaskAction>();
  const actions = ACTIONS.filter((action) => action.states.includes(task.state));

  const execute = async (action: ActionSpec) => {
    setLoading(action.key);
    try {
      const updated = await runTaskAction(task.id, action.key);
      message.success(`已${action.label}`);
      onChanged?.(updated);
    } catch (error) {
      const text = error instanceof Error ? error.message : '任务操作失败';
      if (error instanceof ApiRequestError && error.status === 409) {
        Modal.error({ title: '任务状态已变化', content: text });
        onRefresh?.();
      } else {
        message.error(text);
      }
    } finally {
      setLoading(undefined);
    }
  };

  const trigger = (action: ActionSpec) => {
    if (!action.confirmTitle) {
      void execute(action);
      return;
    }
    Modal.confirm({
      title: action.confirmTitle,
      content: action.confirmContent,
      okText: action.key === 'cancel' ? '确认取消' : action.label,
      cancelText: action.key === 'cancel' ? '再想想' : '取消',
      okButtonProps: { danger: action.danger },
      onOk: () => execute(action),
    });
  };

  if (actions.length === 0) {
    return showEmpty ? (
      <Typography.Text type="secondary">当前状态无可用操作</Typography.Text>
    ) : null;
  }

  return (
    <Space size={mode === 'links' ? 0 : 8} wrap={mode === 'buttons'}>
      {actions.map((action) => {
        const exhausted =
          action.key === 'retry' && (task.attempts ?? 0) >= (task.max_attempts ?? 3);
        const button = (
          <Button
            key={action.key}
            type={mode === 'links' ? 'link' : 'default'}
            size="small"
            danger={action.danger}
            loading={loading === action.key}
            disabled={Boolean(loading) || exhausted}
            style={mode === 'links' ? { paddingInline: 4 } : undefined}
            onClick={(event) => {
              event.stopPropagation();
              trigger(action);
            }}
          >
            {action.label}
          </Button>
        );
        if (!exhausted) return button;
        return (
          <Tooltip key={action.key} title="重试次数已用尽">
            <span style={{ display: 'inline-block' }}>{button}</span>
          </Tooltip>
        );
      })}
    </Space>
  );
}
