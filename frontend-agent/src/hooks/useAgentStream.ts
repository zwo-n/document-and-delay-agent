import { useEffect, useRef, useState } from 'react';
import type { AgentEvent } from '../types';
import { connectAgentStream } from '../api/sse';

/**
 * 특정 세션의 Agent 이벤트 스트림을 구독하고, 누적 로그와 "현재 진행중인 작업" 상태를
 * 함께 관리하는 훅. AgentStatusPanel과 AgentLogTerminal이 이 훅 하나를 공유해서 쓴다.
 *
 * Tool이 나중에 추가돼도 이 훅은 AgentEventType만 보고 동작하므로 수정이 필요 없다.
 */
export interface ToolProgress {
  tool: string;
  taskLabel: string;
  status: 'running' | 'done';
}

export function useAgentStream(sessionId: string | null, active: boolean) {
  const [events, setEvents] = useState<AgentEvent[]>([]);
  const [toolProgress, setToolProgress] = useState<ToolProgress[]>([]);
  const [isRunning, setIsRunning] = useState(false);
  const cleanupRef = useRef<(() => void) | null>(null);

  useEffect(() => {
    if (!sessionId || !active) return;

    setEvents([]);
    setToolProgress([]);
    setIsRunning(true);

    const cleanup = connectAgentStream(sessionId, (event) => {
      setEvents((prev) => [...prev, event]);

      if (event.type === 'TOOL_STARTED' && event.tool) {
        setToolProgress((prev) => {
          const label = event.taskLabel || event.tool!;
          const existingIdx = prev.findIndex((p) => p.tool === event.tool && p.taskLabel === label);
          const next: ToolProgress = { tool: event.tool!, taskLabel: label, status: 'running' };
          if (existingIdx >= 0) {
            const copy = [...prev];
            copy[existingIdx] = next;
            return copy;
          }
          return [...prev, next];
        });
      } else if (event.type === 'TOOL_COMPLETED' && event.tool) {
        setToolProgress((prev) =>
          prev.map((p) =>
            p.tool === event.tool && p.taskLabel === (event.taskLabel || event.tool)
              ? { ...p, status: 'done' as const }
              : p
          )
        );
      }
    });

    cleanupRef.current = cleanup;
    return () => {
      cleanup();
      cleanupRef.current = null;
    };
  }, [sessionId, active]);

  // 워크플로우 호출(POST)이 끝나면 상위 컴포넌트가 isRunning을 꺼줄 수 있도록 setter도 노출.
  return { events, toolProgress, isRunning, setIsRunning };
}
