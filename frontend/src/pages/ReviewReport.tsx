import React, { useState } from 'react';
import { generateReport, getReport } from '../api/client';
import type { ReviewReport } from '../types';

export default function ReviewReportPage({ caseId }: { caseId: string }) {
  const [report, setReport] = useState<ReviewReport | null>(null);
  const [loading, setLoading] = useState(false);

  const handleGenerate = async () => {
    setLoading(true);
    try { const res = await generateReport(caseId); setReport(res.data); }
    catch { alert('보고서 생성 실패'); }
    finally { setLoading(false); }
  };

  const handleLoad = async () => {
    try { const res = await getReport(caseId); setReport(res.data); }
    catch { alert('저장된 보고서가 없습니다.'); }
  };

  const handleDownload = () => {
    if (!report || !report.report_content) return;
    const blob = new Blob([report.report_content], { type: 'text/markdown' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a'); a.href = url; a.download = `report_case_${caseId}.md`; a.click();
    URL.revokeObjectURL(url);
  };

  const handleCopy = () => {
    if (!report || !report.report_content) return;
    navigator.clipboard.writeText(report.report_content);
    alert('보고서가 클립보드에 복사되었습니다.');
  };

  return (
    <div>
      <h3>검토 보고서</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>검토 결과, 위험도, 수정 제안을 종합한 보고서를 생성합니다.</p>
      <div style={{ display: 'flex', gap: 8, marginBottom: 20 }}>
        <button onClick={handleGenerate} disabled={loading} style={btn}>{loading ? '생성 중...' : '보고서 생성'}</button>
        <button onClick={handleLoad} style={{ ...btn, background: '#455a64' }}>저장된 보고서 불러오기</button>
      </div>

      {report && (
        <div>
          <div style={{ display: 'flex', gap: 8, marginBottom: 12 }}>
            <button onClick={handleDownload} style={{ padding: '6px 14px', background: '#2e7d32', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 12 }}>📥 다운로드 (.md)</button>
            <button onClick={handleCopy} style={{ padding: '6px 14px', background: '#1565c0', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 12 }}>📋 복사</button>
          </div>
          <div style={{ background: '#fafafa', padding: 16, borderRadius: 8, border: '1px solid #e0e0e0', maxHeight: 500, overflow: 'auto' }}>
            <pre style={{ whiteSpace: 'pre-wrap', fontSize: 13, fontFamily: 'inherit', lineHeight: 1.6 }}>{report.report_content}</pre>
          </div>
        </div>
      )}
    </div>
  );
}

const btn: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer' };
