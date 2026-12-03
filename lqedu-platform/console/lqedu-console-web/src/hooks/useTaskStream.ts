import { useEffect, useRef, useState } from 'react';
import {
  subscribeTaskEvents,
  type TaskEvent,
  type TaskStreamState,
} from '@/services/task-stream';

export function useTaskStream(onEvent: (event: TaskEvent) => void, enabled = true) {
  const [state, setState] = useState<TaskStreamState>('idle');
  const handler = useRef(onEvent);
  handler.current = onEvent;

  useEffect(() => {
    if (!enabled) {
      setState('idle');
      return undefined;
    }
    return subscribeTaskEvents({
      onEvent: (event) => handler.current(event),
      onState: setState,
    });
  }, [enabled]);

  return state;
}
