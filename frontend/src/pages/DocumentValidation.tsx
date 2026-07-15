import React, { useState } from 'react';
import { getDocuments, getUploadedDocuments, runDocumentAgent } from '../api/client';
import type { AgentResponse, AgentValidationIssue } from '../types';
import AgentLogPanel from '../components/AgentLogPanel';

const SEVERITY_STYLE: Record<string, { label: string; color: string; bg: string }> = {
  high: { label: '높음', color: '#c62828', bg: '#ffebee' },
  medium: { label: '중간', color: '#e65100', bg: '#fff3e0' },
  low: { label: '낮음', color: '#2e7d32', bg: '#e8f5e9' },
};

export default function DocumentValidation({ caseId }: { caseId: string }) {
  const [issues, setIssues] = useState<AgentValidationIssue[]>([]);
  const [lastResponse, setLastResponse] = useState<AgentResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [validated, setValidated] = useState(false);

  // Document Agent 기반 검토: 케이스에 등록된 문서 종류별로 VALIDATION을 실행하고,
  // 문서가 2개 이상이면 CONSISTENCY_VALIDATION(문서간 대조)까지 함께 수행한다.
  const handleValidate = async () => {
    setLoading(true);
    try {
      const documentTypes = await collectDocumentTypes(caseId);
      if (documentTypes.length === 0) {
        alert('검토할 서류가 없습니다. 먼저 서류를 생성하거나 업로드해주세요.');
        return;
      }

      const allIssues: AgentValidationIssue[] = [];
      let last: AgentResponse | null = null;

      for (const documentType of documentTypes) {
        const res = await runDocumentAgent({
          message: `${documentType} 검토해줘`,
          projectId: caseId,
          documentType,
        });
        last = res.data;
        allIssues.push(...res.data.errors, ...res.data.warnings);
      }

      if (documentTypes.length >= 2) {
        const crossRes = await runDocumentAgent({
          message: `${documentTypes.join(', ')} 문서들 비교해줘`,
          projectId: caseId,
          targetDocumentTypes: documentTypes,
        });
        last = crossRes.data;
        if (crossRes.data.crossValidation) {
          for (const row of crossRes.data.crossValidation.rows) {
            if (!row.matched) {
              allIssues.push({
                severity: 'medium',
                issueType: 'cross_document_mismatch',
                documentType: documentTypes.join(', '),
                field: row.field,
                message: `문서 간 '${row.field}' 값이 다릅니다: ${JSON.stringify(row.valuesByDocument)}`,
                regulationReference: '',
                suggestion: row.note || '문서 간 값을 통일해주세요.',
                autoFixable: false,
              });
            }
          }
        }
      }

      setIssues(allIssues);
      setLastResponse(last);
      setValidated(true);
    } catch {
      alert('검토 실패');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div>
      <h3>서류 검토</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>
        Document Agent가 필수 항목 누락, 규정 위반, 서류 간 불일치 등을 자동 검토합니다.
      </p>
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
            <th style={th}>심각도</th><th style={th}>서류</th><th style={th}>문제 항목</th><th style={th}>내용</th><th style={th}>수정 제안</th>
          </tr></thead>
          <tbody>{issues.map((issue, i) => {
            const sev = SEVERITY_STYLE[issue.severity?.toLowerCase()] || SEVERITY_STYLE.low;
            return (
              <tr key={i} style={{ borderBottom: '1px solid #eee' }}>
                <td style={td}><span style={{ padding: '3px 8px', borderRadius: 10, fontSize: 11, fontWeight: 600, color: sev.color, background: sev.bg }}>{sev.label}</span></td>
                <td style={td}>{issue.documentType}</td>
                <td style={td}><code style={{ fontSize: 12 }}>{issue.field || issue.issueType}</code></td>
                <td style={td}>{issue.message}</td>
                <td style={{ ...td, fontSize: 12, color: '#555' }}>{issue.suggestion || '-'}</td>
              </tr>
            );
          })}</tbody>
        </table>
      )}
      {!loading && lastResponse && issues.length === 0 && (
        <p style={{ marginTop: 16, color: '#2e7d32', fontSize: 13 }}>✅ 발견된 이슈가 없습니다.</p>
      )}

      <AgentLogPanel response={lastResponse} />
    </div>
  );
}

/** 케이스에 등록된(생성됨 또는 업로드됨) 서류 종류 목록을 중복 없이 모은다. */
async function collectDocumentTypes(caseId: string): Promise<string[]> {
  const [genRes, upRes] = await Promise.all([getDocuments(caseId), getUploadedDocuments(caseId)]);
  const types = new Set<string>();
  genRes.data.forEach(d => d.document_type && types.add(d.document_type));
  upRes.data.forEach(d => d.document_type && types.add(d.document_type));
  return Array.from(types);
}

const btn: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer' };
const th: React.CSSProperties = { padding: '10px 12px', textAlign: 'left', fontSize: 12 };
const td: React.CSSProperties = { padding: '10px 12px', fontSize: 13 };
