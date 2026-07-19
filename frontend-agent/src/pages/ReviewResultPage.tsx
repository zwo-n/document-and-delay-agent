import React, { useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { getStoredReview, getDocumentDownloadUrl } from '../api/client';
import type { ReviewResult, ValidationIssue, FieldEdit } from '../types';
import IssueEditRow from '../components/IssueEditRow';
import MissingInfoPanel from '../components/MissingInfoPanel';
import { groupMissingFieldIssues } from '../utils/issueGrouping';
import type { MissingFieldGroup } from '../utils/issueGrouping';

export default function ReviewResultPage() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const navigate = useNavigate();
  const [result, setResult] = useState<ReviewResult | null>(null);
  const [loading, setLoading] = useState(true);
  const [expandedDoc, setExpandedDoc] = useState<string | null>(null);

  // "수정" 버튼으로 확정한 값들을 여기 쌓아둔다. key = "documentType#field".
  // 실제 서버 반영은 아무것도 안 하고, 페이지 하단 "재검토 실행"을 눌렀을 때 한 번에 보낸다.
  const [pendingEdits, setPendingEdits] = useState<Record<string, FieldEdit>>({});

  useEffect(() => {
    if (!sessionId) return;
    // Step2/재검토 실행 직후에는 sessionStorage에 캐시된 결과를 우선 쓰고 (한 번 더 서버를 안 때림),
    // 목록에서 재방문했거나 새로고침한 경우엔 저장된 결과를 서버에서 다시 조회한다.
    const cached = sessionStorage.getItem(`review:${sessionId}`);
    if (cached) {
      setResult(JSON.parse(cached));
      setLoading(false);
    }
    getStoredReview(sessionId)
      .then((res) => {
        setResult(res.data);
        sessionStorage.setItem(`review:${sessionId}`, JSON.stringify(res.data));
      })
      .catch((e) => console.error(e))
      .finally(() => setLoading(false));
  }, [sessionId]);

  const stageEdit = (docType: string, field: string, value: string) => {
    setPendingEdits((prev) => ({ ...prev, [`${docType}#${field}`]: { documentType: docType, field, value } }));
  };
  const unstageEdit = (docType: string, field: string) => {
    setPendingEdits((prev) => {
      const next = { ...prev };
      delete next[`${docType}#${field}`];
      return next;
    });
  };

  const pendingCount = Object.keys(pendingEdits).length;

  // "부족한 정보 입력" 패널: 누락 계열 이슈를 개념 단위로 묶어서 한 번에 여러 (문서,필드)에 스테이징한다.
  const [appliedGroupKeys, setAppliedGroupKeys] = useState<Set<string>>(new Set());
  const missingGroups = useMemo(() => {
    if (!result) return [];
    return groupMissingFieldIssues([...result.errors, ...result.warnings]);
  }, [result]);

  const applyMissingGroup = (group: MissingFieldGroup, value: string) => {
    setPendingEdits((prev) => {
      const next = { ...prev };
      for (const inst of group.instances) {
        next[`${inst.documentType}#${inst.field}`] = { documentType: inst.documentType, field: inst.field, value };
      }
      return next;
    });
    setAppliedGroupKeys((prev) => new Set(prev).add(group.key));
  };

  const unapplyMissingGroup = (group: MissingFieldGroup) => {
    setPendingEdits((prev) => {
      const next = { ...prev };
      for (const inst of group.instances) {
        delete next[`${inst.documentType}#${inst.field}`];
      }
      return next;
    });
    setAppliedGroupKeys((prev) => {
      const next = new Set(prev);
      next.delete(group.key);
      return next;
    });
  };

  // 서류별로 이슈를 묶어서, 그 서류 내용 바로 아래에 보여준다.
  // (early return보다 먼저 호출해야 React Hooks 규칙을 지킬 수 있어 최상단에 둔다.)
  const issuesByDocument = useMemo(() => {
    const grouped: Record<string, ValidationIssue[]> = {};
    if (!result) return grouped;
    for (const issue of [...result.errors, ...result.warnings]) {
      if (!grouped[issue.documentType]) grouped[issue.documentType] = [];
      grouped[issue.documentType].push(issue);
    }
    return grouped;
  }, [result]);

  /** 재검토를 진행 화면(Step2AgentProgressPage)에서 실행해, 실시간 로그를 보면서 결과를 기다릴 수 있게 한다. */
  const handleRunReReview = () => {
    if (!sessionId) return;
    navigate(`/sessions/${sessionId}/progress`, {
      state: { mode: 'revise', fieldEdits: Object.values(pendingEdits) },
    });
  };

  if (loading) return <div style={{ padding: 24 }}>검토 결과를 불러오는 중...</div>;
  if (!result) return <div style={{ padding: 24 }}>검토 결과가 없습니다. Step2를 먼저 실행해주세요.</div>;

  const generalIssues = [...result.errors, ...result.warnings].filter(
    (i) => !result.documents.some((d) => d.documentType === i.documentType)
  );

  return (
    <div style={{ maxWidth: 960, margin: '0 auto', padding: 24 }}>
      <h2 style={{ marginBottom: 8 }}>Step 2 결과: 검토 결과</h2>
      <p style={{ color: '#555', marginBottom: 20 }}>{result.summary}</p>

      <MissingInfoPanel
        groups={missingGroups}
        appliedKeys={appliedGroupKeys}
        onApply={applyMissingGroup}
        onUnapply={unapplyMissingGroup}
        sessionId={sessionId}
      />

      {result.newlyGeneratedDocuments.length > 0 && (
        <Section title={`자동 생성된 누락 서류 (${result.newlyGeneratedDocuments.length}건)`}>
          <ul style={{ paddingLeft: 20 }}>
            {result.newlyGeneratedDocuments.map((doc) => (
              <li key={doc.documentType} style={{ marginBottom: 4, fontSize: 13 }}>{doc.documentType}</li>
            ))}
          </ul>
        </Section>
      )}

      {result.documents.length > 0 && sessionId && (
        <Section title={`서류별 내용 및 검증 이슈 (${result.documents.length}건 서류 / 이슈 ${result.errors.length + result.warnings.length}건)`}>
          {result.documents.map((doc) => {
            const docIssues = issuesByDocument[doc.documentType] || [];
            return (
              <div key={doc.documentType} style={{ borderBottom: '1px solid #ddd', padding: '14px 0' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <button
                    onClick={() => setExpandedDoc(expandedDoc === doc.documentType ? null : doc.documentType)}
                    style={docToggleBtn}
                  >
                    {expandedDoc === doc.documentType ? '▼' : '▶'} {doc.documentType}
                    <span style={{ color: '#999', fontSize: 11, marginLeft: 8 }}>
                      {doc.source === 'AI' ? 'AI 생성' : '업로드'} · v{doc.version}
                    </span>
                    {docIssues.length > 0 && (
                      <span style={{ color: '#c62828', fontSize: 11, marginLeft: 8 }}>이슈 {docIssues.length}건</span>
                    )}
                  </button>
                  {(doc.downloadAvailable ?? (doc.hasOriginalFile || doc.displayContent !== '(내용 없음)')) && (
                    <a href={getDocumentDownloadUrl(sessionId, doc.documentType)} style={downloadBtn} download>
                      ⬇ 다운로드
                    </a>
                  )}
                </div>

                {expandedDoc === doc.documentType && (
                  <>
                    <pre style={{
                      whiteSpace: 'pre-wrap', fontSize: 12.5, background: '#fafafa', padding: 12, borderRadius: 4,
                      marginTop: 8, maxHeight: 300, overflow: 'auto', fontFamily: 'monospace',
                    }}>
                      {doc.displayContent}
                    </pre>

                    {/* 토글을 열었을 때만 이 문서의 검증 이슈 전체를 표시한다. */}
                    {docIssues.length > 0 ? (
                      <div style={{ marginTop: 10 }}>
                        {docIssues.map((issue, i) => {
                          const key = `${doc.documentType}#${issue.field}`;
                          return (
                            <IssueEditRow
                              key={`${key}#${i}`}
                              issue={issue}
                              pendingValue={pendingEdits[key]?.value}
                              onStage={(value) => stageEdit(doc.documentType, issue.field, value)}
                              onUnstage={() => unstageEdit(doc.documentType, issue.field)}
                              sessionId={sessionId}
                            />
                          );
                        })}
                      </div>
                    ) : (
                      <p style={{ color: '#2e7d32', fontSize: 12, marginTop: 8 }}>이 서류에서 발견된 이슈가 없습니다.</p>
                    )}
                  </>
                )}
              </div>
            );
          })}
        </Section>
      )}

      {generalIssues.length > 0 && (
        <Section title={`서류에 속하지 않는 이슈 (${generalIssues.length}건)`}>
          {generalIssues.map((issue, i) => (
            <IssueEditRow
              key={i}
              issue={issue}
              pendingValue={pendingEdits[`${issue.documentType}#${issue.field}`]?.value}
              onStage={(value) => stageEdit(issue.documentType, issue.field, value)}
              onUnstage={() => unstageEdit(issue.documentType, issue.field)}
            />
          ))}
        </Section>
      )}

      {result.crossValidation && (
        <Section title={`문서 간 일관성 검사 ${result.crossValidation.hasMismatch ? '(불일치 발견)' : '(모두 일치)'}`}>
          {result.crossValidation.rows.length === 0 ? (
            <p style={{ color: '#666', fontSize: 13 }}>비교 대상 문서가 부족합니다.</p>
          ) : (
            <table style={{ width: '100%', borderCollapse: 'collapse' }}>
              <thead>
                <tr style={{ background: '#f5f5f5', borderBottom: '2px solid #ddd' }}>
                  <th style={th}>항목</th><th style={th}>일치</th><th style={th}>문서별 값</th><th style={th}>비고</th>
                </tr>
              </thead>
              <tbody>
                {result.crossValidation.rows.map((row, i) => (
                  <tr key={i} style={{ borderBottom: '1px solid #eee', background: row.matched ? 'white' : '#fff3e0' }}>
                    <td style={td}>{row.field}</td>
                    <td style={td}>{row.matched ? '✓' : '✗'}</td>
                    <td style={{ ...td, fontSize: 12 }}>
                      {Object.entries(row.valuesByDocument).map(([doc, val]) => (
                        <div key={doc}>{doc}: {val}</div>
                      ))}
                    </td>
                    <td style={{ ...td, fontSize: 12, color: '#555' }}>{row.note}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </Section>
      )}

      <div style={{
        position: 'sticky', bottom: 0, background: 'white', borderTop: '1px solid #ddd',
        padding: '16px 0', marginTop: 20, display: 'flex', justifyContent: 'space-between', alignItems: 'center',
      }}>
        <div style={{ fontSize: 13, color: pendingCount > 0 ? '#e65100' : '#888' }}>
          {pendingCount > 0 ? `수정 예정 ${pendingCount}건 - 재검토를 실행하면 반영됩니다.` : '수정할 이슈가 있으면 "수정" 버튼을 눌러주세요.'}
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={handleRunReReview} style={rerunBtn}>
            ↻ 재검토 실행{pendingCount > 0 ? ` (${pendingCount}건 반영)` : ''}
          </button>
          <button onClick={() => navigate(`/sessions/${sessionId}/decision`)} style={primaryBtn}>
            다음: 수정 여부 선택 →
          </button>
        </div>
      </div>
    </div>
  );
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section style={{ background: 'white', borderRadius: 8, padding: 20, marginBottom: 16, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' }}>
      <h3 style={{ fontSize: 15, marginBottom: 12 }}>{title}</h3>
      {children}
    </section>
  );
}

const th: React.CSSProperties = { padding: '8px 10px', textAlign: 'left', fontSize: 12 };
const td: React.CSSProperties = { padding: '8px 10px', fontSize: 13 };
const primaryBtn: React.CSSProperties = { padding: '12px 24px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
const rerunBtn: React.CSSProperties = { padding: '12px 24px', background: '#616161', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
const docToggleBtn: React.CSSProperties = { background: 'none', border: 'none', cursor: 'pointer', fontSize: 13, fontWeight: 600, textAlign: 'left', padding: 0 };
const downloadBtn: React.CSSProperties = { fontSize: 12, color: '#1a237e', textDecoration: 'none', border: '1px solid #1a237e', padding: '4px 10px', borderRadius: 4 };
