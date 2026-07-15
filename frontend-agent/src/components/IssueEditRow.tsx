import React, { useState } from 'react';
import type { ValidationIssue } from '../types';

const SEVERITY_STYLE: Record<string, { label: string; color: string; bg: string }> = {
  high: { label: '높음', color: '#c62828', bg: '#ffebee' },
  medium: { label: '중간', color: '#e65100', bg: '#fff3e0' },
  low: { label: '낮음', color: '#2e7d32', bg: '#e8f5e9' },
};

/**
 * 검증 이슈 한 건을 보여주고, "수정" 버튼을 누르면 수정 내역을 입력하는 상태로 바뀐다.
 *
 * 이전엔 값을 입력하고 바로 재검토 API를 호출했는데, 그럼 "여러 이슈를 한 번에 고치고
 * 마지막에 한 번만 재검토"가 안 되고 매번 개별 호출이 발생해 헷갈렸다. 지금은 값을 확정하면
 * "수정 예정" 상태로 남아있기만 하고(로컬 상태), 실제 재검토 API 호출은 페이지 하단의
 * "재검토 실행" 버튼을 눌렀을 때 한 번에 일어난다. "재수정"으로 확정 전 값을 다시 고칠 수 있다.
 */
export default function IssueEditRow({
  issue,
  pendingValue,
  onStage,
  onUnstage,
}: {
  issue: ValidationIssue;
  /** 이미 "수정 예정"으로 확정된 값이 있으면 여기 담겨온다 (없으면 undefined). */
  pendingValue?: string;
  onStage: (value: string) => void;
  onUnstage: () => void;
}) {
  const [editing, setEditing] = useState(false);
  const [value, setValue] = useState(pendingValue ?? issue.suggestion ?? '');

  const sev = SEVERITY_STYLE[issue.severity?.toLowerCase()] || SEVERITY_STYLE.low;

  const handleOpen = () => {
    setValue(pendingValue ?? issue.suggestion ?? '');
    setEditing(true);
  };

  const handleConfirm = () => {
    onStage(value);
    setEditing(false);
  };

  const isStaged = pendingValue !== undefined && !editing;

  return (
    <div style={{ borderBottom: '1px solid #eee', padding: '8px 0', background: isStaged ? '#fff8e1' : 'transparent' }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
        <span style={{ padding: '3px 8px', borderRadius: 10, fontSize: 11, fontWeight: 600, color: sev.color, background: sev.bg, flexShrink: 0 }}>
          {sev.label}
        </span>
        <code style={{ fontSize: 12, color: '#555', flexShrink: 0 }}>{issue.field}</code>
        <span style={{ fontSize: 13, flex: 1 }}>{issue.message}</span>
        {!editing && !isStaged && (
          <button onClick={handleOpen} style={editBtn}>수정</button>
        )}
        {isStaged && (
          <>
            <button onClick={handleOpen} style={reeditBtn}>재수정</button>
            <button onClick={onUnstage} style={cancelStageBtn}>취소</button>
          </>
        )}
      </div>

      {!isStaged && issue.suggestion && (
        <div style={{ fontSize: 12, color: '#888', marginTop: 2, marginLeft: 60 }}>제안: {issue.suggestion}</div>
      )}

      {isStaged && (
        <div style={{ fontSize: 12, color: '#e65100', marginTop: 4, marginLeft: 60, fontWeight: 600 }}>
          ✎ 수정 예정: {pendingValue}
        </div>
      )}

      {editing && (
        <div style={{ marginTop: 8, marginLeft: 60 }}>
          <div style={{ fontSize: 12, color: '#666', marginBottom: 6 }}>
            '{issue.field}' 수정 내역을 입력하세요 (기본값은 Agent 제안입니다). "확인"을 누르면 예정 목록에 담기고,
            실제 반영은 페이지 하단의 "재검토 실행"을 눌렀을 때 한 번에 이뤄집니다.
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            <input
              value={value}
              onChange={(e) => setValue(e.target.value)}
              style={{ flex: 1, padding: '8px 10px', border: '1px solid #ccc', borderRadius: 4, fontSize: 13 }}
              autoFocus
            />
            <button onClick={handleConfirm} style={saveBtn}>확인</button>
            <button onClick={() => setEditing(false)} style={cancelBtn}>취소</button>
          </div>
        </div>
      )}
    </div>
  );
}

const editBtn: React.CSSProperties = { padding: '4px 12px', fontSize: 12, background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', flexShrink: 0 };
const reeditBtn: React.CSSProperties = { padding: '4px 12px', fontSize: 12, background: '#e65100', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', flexShrink: 0 };
const cancelStageBtn: React.CSSProperties = { padding: '4px 12px', fontSize: 12, background: '#e0e0e0', color: '#333', border: 'none', borderRadius: 4, cursor: 'pointer', flexShrink: 0 };
const saveBtn: React.CSSProperties = { padding: '8px 16px', fontSize: 12, background: '#2e7d32', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer' };
const cancelBtn: React.CSSProperties = { padding: '8px 16px', fontSize: 12, background: '#e0e0e0', color: '#333', border: 'none', borderRadius: 4, cursor: 'pointer' };
