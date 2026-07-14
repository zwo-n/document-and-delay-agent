import React from 'react';
import type { ToolProgress } from '../hooks/useAgentStream';

/**
 * Claude/Kiro/Cursor 스타일의 "Agent Status" 패널.
 * TOOL_STARTED/TOOL_COMPLETED 이벤트만으로 갱신되므로, Tool이 나중에 추가돼도 수정이 필요 없다.
 */
export default function AgentStatusPanel({ toolProgress, finished }: { toolProgress: ToolProgress[]; finished: boolean }) {
  const doneCount = toolProgress.filter((p) => p.status === 'done').length;

  return (
    <div style={{ background: '#1e1e2e', borderRadius: 8, overflow: 'hidden' }}>
      <div style={{
        padding: '10px 14px', borderBottom: '1px solid #313244',
        display: 'flex', justifyContent: 'space-between', alignItems: 'center',
      }}>
        <span style={{ color: '#89b4fa', fontWeight: 700, fontSize: 13, fontFamily: 'monospace' }}>Agent Status</span>
        <span style={{ color: '#6c7086', fontSize: 11, fontFamily: 'monospace' }}>
          {doneCount}/{toolProgress.length}
        </span>
      </div>

      <div style={{ padding: '10px 14px', fontFamily: 'monospace', fontSize: 13 }}>
        {toolProgress.length === 0 && (
          <div style={{ color: '#6c7086' }}>{finished ? '작업이 없었습니다.' : '작업을 준비하는 중...'}</div>
        )}
        {toolProgress.map((p, idx) => (
          <div
            key={`${p.tool}-${p.taskLabel}-${idx}`}
            style={{
              padding: '6px 8px', borderRadius: 4, marginBottom: 4,
              background: p.status === 'running' ? 'rgba(249,226,175,0.1)' : 'transparent',
              display: 'flex', alignItems: 'center', gap: 8,
            }}
          >
            {p.status === 'running' ? (
              <>
                <span style={{ color: '#f9e2af', animation: 'pulse 1.5s infinite' }}>●</span>
                <span style={{ color: '#f9e2af' }}>{p.taskLabel}</span>
                <span style={{ color: '#6c7086', fontSize: 11 }}>진행 중</span>
              </>
            ) : (
              <>
                <span style={{ color: '#a6e3a1' }}>✓</span>
                <span style={{ color: '#a6e3a1' }}>{p.taskLabel}</span>
              </>
            )}
          </div>
        ))}
      </div>

      {finished && toolProgress.length > 0 && (
        <div style={{ padding: '8px 14px', borderTop: '1px solid #313244', color: '#a6e3a1', fontWeight: 600, fontSize: 12, fontFamily: 'monospace' }}>
          ✓ 전체 작업 완료
        </div>
      )}
    </div>
  );
}
