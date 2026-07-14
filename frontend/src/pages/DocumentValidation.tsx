import React, { useState, useEffect } from 'react';
import { validateCase, getIssues, fixIssue } from '../api/client';
import type { ValidationIssue } from '../types';

const SEVERITY_STYLE: Record<string, { label: string; color: string; bg: string }> = {
  HIGH: { label: '높음', color: '#c62828', bg: '#ffebee' },
  MEDIUM: { label: '중간', color: '#e65100', bg: '#fff3e0' },
  LOW: { label: '낮음', color: '#2e7d32', bg: '#e8f5e9' },
};

export default function DocumentValidation({ caseId }: { caseId: string }) {
  const [issues, setIssues] = useState<ValidationIssue[]>([]);
  const [loading, setLoading] = useState(false);
  const [validated, setValidated] = useState(false);

  useEffect(() => { loadIssues(); }, [caseId]);
  const loadIssues = async () => { try { const res = await getIssues(caseId); setIssues(res.data); } catch {} };

  const handleValidate = async () => {
    setLoading(true);
    try { const res = await validateCase(caseId); setIssues(res.data); setValidated(true); }
    catch { alert('검토 실패'); }
    finally { setLoading(false); }
  };

  const handleFix = async (issue: ValidationIssue) => {
    try { await fixIssue(caseId, `${issue.document_type}#${issue._index}`); loadIssues(); }
    catch { alert('수정 실패'); }
  };

  return (
    <div>
      <h3>서류 검토</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>필수 항목 누락, 서류 간 불일치, 국가별 규제 등을 자동 검토합니다.</p>
      <button onClick={handleValidate} disabled={loading} style={btn}>{loading ? '검토 중...' : '검토 실행'}</button>

      {validated && issues.length === 0 && (
        <div style={{ marginTop: 20, padding: 16, background: '#e8f5e9', borderRadius: 8, border: '1px solid #c8e6c9' }}>
          <span style={{ color: '#2e7d32', fontWeight: 600 }}>검토 완료 - 발견된 이슈가 없습니다.</span>
          <p style={{ color: '#555', fontSize: 13, margin: '8px 0 0' }}>서류가 규정에 적합하게 작성되었습니다.</p>
        </div>
      )}

      {issues.length > 0 && (
        <table style={{ width: '100%', borderCollapse: 'collapse', marginTop: 20 }}>
          <thead><tr style={{ background: '#f5f5f5', borderBottom: '2px solid #ddd' }}>
            <th style={th}>심각도</th><th style={th}>문제 항목</th><th style={th}>내용</th><th style={th}>수정 제안</th><th style={th}>조치</th>
          </tr></thead>
          <tbody>{issues.map(issue => {
            const sev = SEVERITY_STYLE[issue.severity] || SEVERITY_STYLE.LOW;
            return (
              <tr key={`${issue.document_type}#${issue._index}`} style={{ borderBottom: '1px solid #eee', opacity: issue.resolved ? 0.5 : 1 }}>
                <td style={td}><span style={{ padding: '3px 8px', borderRadius: 10, fontSize: 11, fontWeight: 600, color: sev.color, background: sev.bg }}>{sev.label}</span></td>
                <td style={td}><code style={{ fontSize: 12 }}>{issue.issue_type}</code></td>
                <td style={td}>{issue.message}</td>
                <td style={{ ...td, fontSize: 12, color: '#555' }}>{issue.suggestion || '-'}</td>
                <td style={td}>
                  {issue.resolved ? <span style={{ color: '#2e7d32', fontSize: 12 }}>✅ 해결됨</span> :
                    issue.auto_fixable ? <button onClick={() => handleFix(issue)} style={fixBtn}>수정 반영</button> :
                    <span style={{ fontSize: 11, color: '#888' }}>수동 수정 필요</span>}
                </td>
              </tr>
            );
          })}</tbody>
        </table>
      )}
    </div>
  );
}

const btn: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer' };
const fixBtn: React.CSSProperties = { padding: '4px 10px', background: '#2e7d32', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 12 };
const th: React.CSSProperties = { padding: '10px 12px', textAlign: 'left', fontSize: 12 };
const td: React.CSSProperties = { padding: '10px 12px', fontSize: 13 };
