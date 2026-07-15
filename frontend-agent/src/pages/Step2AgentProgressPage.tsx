import React, { useEffect, useRef, useState } from 'react';
import { useLocation, useNavigate, useParams } from 'react-router-dom';
import { startDocumentReview, reviseAndReReview } from '../api/client';
import { useAgentStream } from '../hooks/useAgentStream';
import AgentStatusPanel from '../components/AgentStatusPanel';
import AgentLogTerminal from '../components/AgentLogTerminal';
import type { FieldEdit } from '../types';

interface RevisionState {
  mode: 'revise';
  fieldEdits: FieldEdit[];
}

/**
 * Step2 (및 Step2-1 재검토) 실행 화면. SSE로 실시간 로그/상태를 보여주면서,
 * 동시에 실제 워크플로우 API를 호출한다 (SSE는 그 실행의 진행상황을 보여주는 채널).
 *
 * 최초 실행(Step1 -> 이 화면)과 재검토(검토결과 화면에서 "재검토 실행" -> 이 화면)를
 * 같은 화면으로 처리한다. router state의 mode로 구분하며, 재검토 실행 시에도 이 화면으로
 * 이동해 로그를 볼 수 있게 한 것이 이번 수정의 핵심이다 (이전엔 재검토가 같은 페이지에서
 * 조용히 API만 호출해서 진행 중인지 알 수 없었다).
 */
export default function Step2AgentProgressPage() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const navigate = useNavigate();
  const location = useLocation();
  const revisionState = location.state as RevisionState | undefined;
  const isRevision = revisionState?.mode === 'revise';

  const { events, toolProgress, isRunning, setIsRunning } = useAgentStream(sessionId ?? null, true);
  const [error, setError] = useState<string | null>(null);
  const startedRef = useRef(false);

  useEffect(() => {
    if (!sessionId || startedRef.current) return;
    startedRef.current = true;

    const run = async () => {
      try {
        const res = isRevision
          ? await reviseAndReReview(sessionId, { fieldEdits: revisionState!.fieldEdits })
          : await startDocumentReview(sessionId);
        sessionStorage.setItem(`review:${sessionId}`, JSON.stringify(res.data));
        setIsRunning(false);
        navigate(`/sessions/${sessionId}/review`);
      } catch (e) {
        console.error(e);
        setError(isRevision ? '재검토 실행 중 오류가 발생했습니다.' : 'Document Agent 실행 중 오류가 발생했습니다.');
        setIsRunning(false);
      }
    };
    run();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessionId]);

  return (
    <div style={{ maxWidth: 900, margin: '0 auto', padding: 24 }}>
      <h2 style={{ marginBottom: 16 }}>
        {isRevision ? 'Step 2-1. 재검토 실행 중' : 'Step 2. Document Agent 실행 중'}
      </h2>
      {isRevision && (
        <p style={{ color: '#666', fontSize: 13, marginBottom: 12 }}>
          수정 예정 {revisionState!.fieldEdits.length}건을 반영하여 검증/문서간비교/규정검토를 다시 수행합니다.
        </p>
      )}
      {error && <div style={{ color: '#c62828', marginBottom: 12 }}>{error}</div>}

      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.4fr', gap: 16 }}>
        <AgentStatusPanel toolProgress={toolProgress} finished={!isRunning} />
        <AgentLogTerminal events={events} />
      </div>

      {isRunning && (
        <p style={{ marginTop: 16, color: '#666', fontSize: 13 }}>
          {isRevision
            ? '검증, 문서 간 대조, 규정 검토를 다시 수행하고 있습니다. 완료되면 자동으로 검토 결과 화면으로 이동합니다.'
            : '업로드 문서 분석부터 규정 검토, 문서 간 대조까지 자동으로 진행됩니다. 완료되면 자동으로 다음 화면으로 이동합니다.'}
        </p>
      )}
    </div>
  );
}
