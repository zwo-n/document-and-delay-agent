import React, { useState } from 'react';
import type { AgentResponse } from '../types';

/**
 * Document Agent 실행 결과를 "상세 로그 보기" 토글로 보여주는 패널.
 * 상시 노출되는 터미널이 아니라, 버튼을 눌렀을 때만 펼쳐진다.
 * 어떤 Tool이 어떤 순서로 실행됐는지, Agent의 요약, 참고한 규정 근거를 보여준다.
 */
export default function AgentLogPanel({ response }: { response: AgentResponse | null }) {
  const [expanded, setExpanded] = useState(false);

  if (!response) return null;

  return (
    <div style={{ marginTop: 12, border: '1px solid #e0e0e0', borderRadius: 6, background: '#fafafa' }}>
      <button
        onClick={() => setExpanded(v => !v)}
        style={{
          width: '100%', textAlign: 'left', padding: '8px 12px', background: 'transparent',
          border: 'none', cursor: 'pointer', fontSize: 12, color: '#1a237e', fontFamily: 'monospace',
          display: 'flex', justifyContent: 'space-between', alignItems: 'center',
        }}
      >
        <span>🤖 Agent 실행 로그 {expanded ? '숨기기' : '상세 로그 보기'}</span>
        <span>{expanded ? '▲' : '▼'}</span>
      </button>

      {expanded && (
        <div style={{
          padding: '10px 12px', borderTop: '1px solid #e0e0e0', fontFamily: 'monospace',
          fontSize: 12, color: '#333', maxHeight: 320, overflow: 'auto', background: '#1e1e2e',
        }}>
          <LogLine label="선택된 Tool" value={response.toolsExecuted?.join(' → ') || '(없음)'} color="#a6e3a1" />
          <LogLine label="요약" value={response.summary} color="#cdd6f4" />
          {response.references && response.references.length > 0 && (
            <LogLine label={`Knowledge Base 참고 자료 (${response.references.length}건)`}
              value={response.references.map((r, i) => `[${i + 1}] ${r.slice(0, 200)}${r.length > 200 ? '...' : ''}`).join('\n')}
              color="#f9e2af" />
          )}
          <details style={{ marginTop: 8 }}>
            <summary style={{ cursor: 'pointer', color: '#89b4fa' }}>raw JSON 응답 보기</summary>
            <pre style={{ whiteSpace: 'pre-wrap', color: '#cdd6f4', marginTop: 6 }}>
              {JSON.stringify(response, null, 2)}
            </pre>
          </details>
        </div>
      )}
    </div>
  );
}

function LogLine({ label, value, color }: { label: string; value: string; color: string }) {
  return (
    <div style={{ marginBottom: 8 }}>
      <div style={{ color: '#6c7086' }}>$ {label}</div>
      <div style={{ color, whiteSpace: 'pre-wrap' }}>{value}</div>
    </div>
  );
}
