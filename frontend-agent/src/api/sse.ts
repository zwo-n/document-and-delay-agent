import type { AgentEvent } from '../types';
import { API_ROOT } from './client';

/**
 * Agent 실행 이벤트 스트림에 연결한다. 브라우저 내장 EventSource만 사용해
 * (신규 라이브러리 의존성 없음) 백엔드의 SSE 엔드포인트(GET /workflow/sessions/{id}/stream)를 구독한다.
 *
 * @returns 연결을 끊는 cleanup 함수
 */
export function connectAgentStream(sessionId: string, onEvent: (event: AgentEvent) => void): () => void {
  const url = `${API_ROOT}/workflow/sessions/${sessionId}/stream`;
  const eventSource = new EventSource(url);

  eventSource.addEventListener('agent-event', (e: MessageEvent) => {
    try {
      const parsed: AgentEvent = JSON.parse(e.data);
      onEvent(parsed);
    } catch (err) {
      console.error('[AgentStream] 이벤트 파싱 실패', err);
    }
  });

  eventSource.onerror = () => {
    // 워크플로우가 끝나면 서버가 emitter.complete()를 호출해 연결이 정상 종료된다.
    // readyState가 CLOSED가 아니면 브라우저가 자동 재연결을 시도한다.
  };

  return () => eventSource.close();
}
