import { apiUrl } from '@/config/env';
import { authHeaders } from './auth';

export type TaskStreamState = 'idle' | 'connecting' | 'live' | 'reconnecting' | 'offline';

export interface TaskEvent {
  id: string;
  taskId: string;
  fromState?: string | null;
  toState: string;
  actor?: string;
  message?: string;
  at?: string;
}

interface RawTaskEvent {
  id?: string;
  taskId?: string;
  task_id?: string;
  fromState?: string | null;
  from_state?: string | null;
  toState?: string;
  to_state?: string;
  actor?: string;
  message?: string;
  at?: string;
}

interface Subscriber {
  onEvent: (event: TaskEvent) => void;
  onState?: (state: TaskStreamState) => void;
}

const subscribers = new Set<Subscriber>();
let controller: AbortController | null = null;
let reconnectTimer: number | undefined;
let lastEventId: string | null = null;
let attempt = 0;
let authFailed = false;
let state: TaskStreamState = 'idle';

function notifyState(next: TaskStreamState) {
  if (state === next) return;
  state = next;
  subscribers.forEach((subscriber) => {
    try {
      subscriber.onState?.(next);
    } catch {
      // 单个订阅者的渲染异常不应中断共享事件流。
    }
  });
}

function notifyEvent(event: TaskEvent) {
  subscribers.forEach((subscriber) => {
    try {
      subscriber.onEvent(event);
    } catch {
      // 同上。
    }
  });
}

function handleFrame(frame: string) {
  let id: string | undefined;
  let eventName = 'message';
  const data: string[] = [];

  for (const line of frame.split('\n')) {
    if (!line || line.startsWith(':')) continue;
    const colon = line.indexOf(':');
    const field = colon === -1 ? line : line.slice(0, colon);
    const value = colon === -1 ? '' : line.slice(colon + 1).replace(/^ /, '');
    if (field === 'id') {
      id = value;
    } else if (field === 'event') {
      eventName = value;
    } else if (field === 'data') {
      data.push(value);
    }
  }

  if (id) lastEventId = id;
  if (eventName !== 'task' || data.length === 0) return;

  try {
    const raw = JSON.parse(data.join('\n')) as RawTaskEvent;
    const taskId = raw.taskId || raw.task_id;
    if (!taskId) return;
    notifyEvent({
      id: raw.id || id || '',
      taskId,
      fromState: raw.fromState ?? raw.from_state ?? null,
      toState: raw.toState || raw.to_state || '',
      actor: raw.actor,
      message: raw.message,
      at: raw.at,
    });
  } catch {
    // 忽略无法解析的事件，不因单条脏数据断开 SSE。
  }
}

async function connect() {
  if (subscribers.size === 0 || controller) return;

  const current = new AbortController();
  controller = current;
  notifyState(attempt === 0 ? 'connecting' : 'reconnecting');

  const headers: Record<string, string> = {
    Accept: 'text/event-stream',
    ...authHeaders(),
  };
  if (lastEventId) {
    headers['Last-Event-ID'] = lastEventId;
  }

  try {
    const response = await fetch(apiUrl('/api/v1/tasks/stream'), {
      headers,
      signal: current.signal,
      cache: 'no-store',
    });
    if (response.status === 401 || response.status === 403) {
      authFailed = true;
      notifyState('offline');
      return;
    }
    if (!response.ok || !response.body) {
      throw new Error(`任务事件流连接失败（${response.status}）`);
    }

    attempt = 0;
    notifyState('live');
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';

    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n');
      let boundary = buffer.indexOf('\n\n');
      while (boundary >= 0) {
        const frame = buffer.slice(0, boundary);
        buffer = buffer.slice(boundary + 2);
        handleFrame(frame);
        boundary = buffer.indexOf('\n\n');
      }
    }
  } catch {
    // 由 finally 统一安排重连；主动 abort 时 subscribers 已清空，不会重连。
  } finally {
    if (controller === current) controller = null;
    if (subscribers.size === 0) {
      notifyState('idle');
      return;
    }
    if (authFailed) {
      notifyState('offline');
      return;
    }
    attempt += 1;
    const delay = Math.min(1000 * 2 ** Math.min(attempt - 1, 4), 10_000);
    notifyState('reconnecting');
    reconnectTimer = window.setTimeout(() => {
      reconnectTimer = undefined;
      void connect();
    }, delay);
  }
}

function stop() {
  if (reconnectTimer) {
    window.clearTimeout(reconnectTimer);
    reconnectTimer = undefined;
  }
  controller?.abort();
  controller = null;
  attempt = 0;
  authFailed = false;
  lastEventId = null;
  notifyState('idle');
}

/**
 * 共享一条带 Bearer 认证的 SSE 连接。设置 EventSource 无法附加 Authorization，
 * 所以这里用 fetch ReadableStream 解析 text/event-stream，并在断线后携带
 * Last-Event-ID 自动重连。
 */
export function subscribeTaskEvents(subscriber: Subscriber) {
  subscribers.add(subscriber);
  if (subscribers.size === 1) {
    authFailed = false;
  }
  subscriber.onState?.(state);
  if (!authFailed) {
    void connect();
  }
  return () => {
    subscribers.delete(subscriber);
    if (subscribers.size === 0) {
      stop();
    }
  };
}
