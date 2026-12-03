import { Tag } from 'antd';
import type { TaskStreamState } from '@/services/task-stream';

const META: Record<TaskStreamState, { color: string; text: string }> = {
  idle: { color: 'default', text: '未连接' },
  connecting: { color: 'processing', text: '连接中' },
  live: { color: 'success', text: '实时' },
  reconnecting: { color: 'warning', text: '重连中' },
  offline: { color: 'error', text: '离线' },
};

export default function TaskStreamStatus({ state }: { state: TaskStreamState }) {
  const meta = META[state];
  return (
    <Tag color={meta.color} bordered={false}>
      {meta.text}
    </Tag>
  );
}
