import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { listSessions, getSessionDetail } from '../api/client';
import type { WorkflowSessionSummary, WorkflowSessionDetail } from '../types';

const STATUS_CONFIG: Record<string, { label: string; color: string; bg: string }> = {
  draft: { label: '작성 중', color: '#616161', bg: '#eeeeee' },
  review_pending: { label: '검토 대기', color: '#e65100', bg: '#fff3e0' },
  review_completed: { label: '검토 완료', color: '#1565c0', bg: '#e3f2fd' },
  needs_correction: { label: '수정 필요', color: '#c62828', bg: '#ffebee' },
  customs_cleared: { label: '통관 완료', color: '#2e7d32', bg: '#e8f5e9' },
};

/**
 * 첫 화면. 기존 frontend의 Dashboard처럼 지금까지 만든 수출 건들을 목록으로 보여준다.
 * "새 수출 건 생성"은 별도 버튼(Step1 페이지)으로 분리해, 첫 화면=목록 / 생성=별도 진입점 구조를 유지한다.
 */
export default function SessionListPage() {
  const [sessions, setSessions] = useState<WorkflowSessionSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  useEffect(() => {
    listSessions()
      .then((res) => setSessions(res.data))
      .catch((e) => console.error(e))
      .finally(() => setLoading(false));
  }, []);

  /** 목록에서 건을 클릭하면 상세를 조회해 어디까지 진행됐는지 보고 그 단계로 바로 이동한다. */
  const handleOpen = async (sessionId: string) => {
    try {
      const res = await getSessionDetail(sessionId);
      navigate(resolveResumePath(sessionId, res.data));
    } catch (e) {
      console.error(e);
      navigate(`/sessions/${sessionId}/progress`);
    }
  };

  return (
    <div style={{ maxWidth: 1000, margin: '32px auto', padding: '0 24px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 24 }}>
        <h2>수출 건 목록</h2>
        <button onClick={() => navigate('/new')} style={btnPrimary}>+ 새 수출 건 생성</button>
      </div>

      {loading ? (
        <p>로딩 중...</p>
      ) : sessions.length === 0 ? (
        <div style={{ textAlign: 'center', padding: 60, color: '#666' }}>
          <p style={{ fontSize: 18 }}>등록된 수출 건이 없습니다.</p>
          <p>위 버튼을 눌러 새 수출 건을 생성해보세요.</p>
        </div>
      ) : (
        <table style={{ width: '100%', borderCollapse: 'collapse', background: 'white', borderRadius: 8, overflow: 'hidden', boxShadow: '0 1px 3px rgba(0,0,0,0.1)' }}>
          <thead>
            <tr style={{ background: '#fafafa', borderBottom: '2px solid #eee' }}>
              <th style={th}>제목</th>
              <th style={th}>수출국 → 수입국</th>
              <th style={th}>품목</th>
              <th style={th}>상태</th>
              <th style={th}>생성일</th>
              <th style={th}></th>
            </tr>
          </thead>
          <tbody>
            {sessions.map((s) => {
              const st = STATUS_CONFIG[s.status] || STATUS_CONFIG.draft;
              return (
                <tr key={s.sessionId} onClick={() => handleOpen(s.sessionId)} style={{ cursor: 'pointer', borderBottom: '1px solid #f0f0f0' }}>
                  <td style={td}><strong>{s.title}</strong></td>
                  <td style={td}>{s.exportCountry} → {s.importCountry}</td>
                  <td style={td}>{s.itemName}</td>
                  <td style={td}>
                    <span style={{ padding: '4px 10px', borderRadius: 12, fontSize: 12, fontWeight: 600, color: st.color, background: st.bg }}>{st.label}</span>
                  </td>
                  <td style={{ ...td, color: '#888', fontSize: 13 }}>{s.createdAt?.split('T')[0]}</td>
                  <td style={td}>
                    <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
                      {s.reportAvailable && (
                        <span
                          onClick={(e) => { e.stopPropagation(); navigate(`/sessions/${s.sessionId}/report`); }}
                          style={{ fontSize: 12, color: '#1a237e', textDecoration: 'underline' }}
                        >
                          보고서 보기
                        </span>
                      )}
                      {s.reportAvailable && (
                        <span
                          onClick={(e) => { e.stopPropagation(); navigate(`/sessions/${s.sessionId}/customs-history`); }}
                          style={{
                            fontSize: 12, padding: '3px 8px', borderRadius: 4, cursor: 'pointer',
                            color: s.customsHistoryAvailable ? '#2e7d32' : '#1a237e',
                            border: `1px solid ${s.customsHistoryAvailable ? '#2e7d32' : '#1a237e'}`,
                          }}
                        >
                          {s.customsHistoryAvailable ? '통관 이력 보기' : '통관 이력 기입'}
                        </span>
                      )}
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
    </div>
  );
}

/** 상세 플래그를 보고 어느 화면으로 이어서 진행할지 결정한다. */
function resolveResumePath(sessionId: string, detail: WorkflowSessionDetail): string {
  if (detail.reportAvailable) return `/sessions/${sessionId}/report`;
  if (detail.predictionAvailable) return `/sessions/${sessionId}/prediction`;
  if (detail.hasReviewedIssues) return `/sessions/${sessionId}/review`;
  if (detail.documentCount > 0) return `/sessions/${sessionId}/progress`;
  return `/sessions/${sessionId}/progress`;
}

const btnPrimary: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 6, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
const th: React.CSSProperties = { padding: '12px 16px', textAlign: 'left', fontSize: 13, color: '#555' };
const td: React.CSSProperties = { padding: '12px 16px', fontSize: 14 };
