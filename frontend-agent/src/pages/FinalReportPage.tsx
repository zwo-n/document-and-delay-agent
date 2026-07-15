import React, { useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import { generateFinalReport, getFinalReport } from '../api/client';
import type { FinalReport } from '../types';

export default function FinalReportPage() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const [report, setReport] = useState<FinalReport | null>(null);
  const [loading, setLoading] = useState(true);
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

  if (loading) return <div style={{ padding: 24 }}>최종 보고서 생성 중...</div>;
  if (!report) return <div style={{ padding: 24 }}>보고서를 불러오지 못했습니다.</div>;

  return (
    <div style={{ maxWidth: 800, margin: '0 auto', padding: 24 }}>
      <h2 style={{ marginBottom: 8 }}>Step 4. 최종 보고서</h2>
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
        <pre style={{ whiteSpace: 'pre-wrap', fontSize: 13, fontFamily: 'inherit', lineHeight: 1.6 }}>
          {report.reportContent}
        </pre>
      </section>
    </div>
  );
}

const card: React.CSSProperties = { background: 'white', borderRadius: 8, padding: 20, marginBottom: 16, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' };
