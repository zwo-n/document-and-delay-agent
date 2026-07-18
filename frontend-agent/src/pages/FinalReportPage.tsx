import React, { useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { generateFinalReport, getFinalReport } from '../api/client';
import type { FinalReport } from '../types';
import ReportLoadingAnimation from '../components/ReportLoadingAnimation';
import { downloadReportAsDocx, downloadReportAsPdf } from '../utils/reportExport';

export default function FinalReportPage() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const [report, setReport] = useState<FinalReport | null>(null);
  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState<'docx' | 'pdf' | null>(null);
  const startedRef = React.useRef(false);

  useEffect(() => {
    if (!sessionId || startedRef.current) return;
    startedRef.current = true;

    // 목록에서 재방문했을 때는 이미 만들어진 보고서를 다시 생성하지 않고 조회만 한다.
    // 없으면(첫 방문) 그때 새로 생성한다.
    getFinalReport(sessionId)
      .then((res) => setReport(res.data))
      .catch(() =>
        generateFinalReport(sessionId)
          .then((res) => setReport(res.data))
          .catch((e) => console.error(e))
      )
      .finally(() => setLoading(false));
  }, [sessionId]);

  if (loading) {
    return (
      <div style={{ maxWidth: 480, margin: '0 auto', padding: '80px 24px', textAlign: 'center' }}>
        <ReportLoadingAnimation />
        <div style={{ fontSize: 15, fontWeight: 600, color: '#1a237e', marginBottom: 6 }}>최종 보고서 생성 중...</div>
        <div style={{ fontSize: 13, color: '#888' }}>검토/예측 결과를 종합해 보고서를 작성하고 있습니다.</div>
      </div>
    );
  }
  if (!report) return <div style={{ padding: 24 }}>보고서를 불러오지 못했습니다.</div>;

  const fileBaseName = `최종보고서_${sessionId ?? 'report'}`;

  const handleExport = async (format: 'docx' | 'pdf') => {
    if (!report?.reportContent || exporting) return;
    setExporting(format);
    try {
      if (format === 'docx') await downloadReportAsDocx(report.reportContent, fileBaseName);
      else await downloadReportAsPdf(report.reportContent, fileBaseName);
    } catch (e) {
      console.error(e);
      alert('파일을 생성하는 중 오류가 발생했습니다.');
    } finally {
      setExporting(null);
    }
  };

  return (
    <div style={{ maxWidth: 800, margin: '0 auto', padding: 24 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 12 }}>
        <h2 style={{ marginBottom: 8 }}>Step 4. 최종 보고서</h2>
        <div style={{ display: 'flex', gap: 8, flexShrink: 0 }}>
          <button onClick={() => handleExport('docx')} disabled={!report.reportContent || exporting !== null} style={downloadBtn}>
            {exporting === 'docx' ? '생성 중...' : '⬇ DOCX'}
          </button>
          <button onClick={() => handleExport('pdf')} disabled={!report.reportContent || exporting !== null} style={downloadBtn}>
            {exporting === 'pdf' ? '생성 중...' : '⬇ PDF'}
          </button>
        </div>
      </div>
      <p style={{ marginBottom: 20 }}>
        <strong>최종 판정: </strong>
        <span style={{ padding: '3px 10px', borderRadius: 10, background: '#e8eaf6', color: '#1a237e', fontWeight: 600 }}>
          {report.finalDecision}
        </span>
      </p>

      {report.revisionHistory.length > 0 && (
        <section style={card}>
          <h3 style={{ fontSize: 15, marginBottom: 10 }}>수정 내용</h3>
          <ul style={{ paddingLeft: 20, fontSize: 13 }}>
            {report.revisionHistory.map((r, i) => <li key={i}>{r}</li>)}
          </ul>
        </section>
      )}

      {report.prediction && (
        <section style={card}>
          <h3 style={{ fontSize: 15, marginBottom: 10 }}>지연 위험도 / 예상 통관 기간</h3>
          <p style={{ fontSize: 13 }}>위험 등급: <strong>{report.prediction.riskLevel}</strong> ({report.prediction.riskScore}점)</p>
          <p style={{ fontSize: 13 }}>예상 소요: <strong>{report.prediction.expectedDuration}</strong></p>
        </section>
      )}

      <section style={card}>
        <h3 style={{ fontSize: 15, marginBottom: 10 }}>보고서 본문</h3>
        <style>{MARKDOWN_BODY_CSS}</style>
        <div className="markdown-body" style={markdownBody}>
          <ReactMarkdown remarkPlugins={[remarkGfm]}>{report.reportContent ?? ''}</ReactMarkdown>
        </div>
      </section>
    </div>
  );
}

const card: React.CSSProperties = { background: 'white', borderRadius: 8, padding: 20, marginBottom: 16, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' };
const downloadBtn: React.CSSProperties = {
  padding: '8px 14px', background: 'white', color: '#1a237e', border: '1px solid #1a237e',
  borderRadius: 4, cursor: 'pointer', fontSize: 13, fontWeight: 600, whiteSpace: 'nowrap',
};
const markdownBody: React.CSSProperties = { fontSize: 13, lineHeight: 1.7, color: '#222' };

/**
 * ReactMarkdown이 만들어내는 h1~h6/table/code 등 순수 시맨틱 태그에 최소한의 보고서용
 * 스타일을 입힌다. inline style 객체로는 자식 셀렉터(th/td 등)를 표현할 수 없어 <style> 태그로 처리.
 */
const MARKDOWN_BODY_CSS = `
  .markdown-body h1 { font-size: 20px; margin: 18px 0 10px; font-weight: 700; }
  .markdown-body h2 { font-size: 17px; margin: 16px 0 8px; font-weight: 700; border-bottom: 1px solid #eee; padding-bottom: 6px; }
  .markdown-body h3 { font-size: 15px; margin: 14px 0 6px; font-weight: 700; }
  .markdown-body h4 { font-size: 13px; margin: 12px 0 6px; font-weight: 700; }
  .markdown-body p { margin: 8px 0; }
  .markdown-body ul, .markdown-body ol { margin: 8px 0; padding-left: 22px; }
  .markdown-body li { margin: 3px 0; }
  .markdown-body strong { font-weight: 700; }
  .markdown-body code { background: #f5f5f7; padding: 2px 5px; border-radius: 3px; font-size: 12px; }
  .markdown-body table { width: 100%; border-collapse: collapse; margin: 12px 0; font-size: 12.5px; }
  .markdown-body th, .markdown-body td { border: 1px solid #e0e0e0; padding: 6px 10px; text-align: left; }
  .markdown-body th { background: #e8eaf6; color: #1a237e; font-weight: 600; }
  .markdown-body blockquote { margin: 8px 0; padding: 6px 12px; border-left: 3px solid #c5cae9; color: #555; background: #fafafa; }
  .markdown-body hr { border: none; border-top: 1px solid #e0e0e0; margin: 16px 0; }
`;
