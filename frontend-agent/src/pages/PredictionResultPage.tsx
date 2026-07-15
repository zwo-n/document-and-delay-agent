import React, { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { proceedToPrediction } from '../api/client';
import type { PredictionResult } from '../types';
import TransportLoadingAnimation from '../components/TransportLoadingAnimation';

const RISK_COLOR: Record<string, string> = { high: '#c62828', medium: '#e65100', low: '#2e7d32' };

export default function PredictionResultPage() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const navigate = useNavigate();
  const [result, setResult] = useState<PredictionResult | null>(null);
  const [loading, setLoading] = useState(true);
  const startedRef = React.useRef(false);

  useEffect(() => {
    if (!sessionId || startedRef.current) return;
    startedRef.current = true;
    proceedToPrediction(sessionId)
      .then((res) => setResult(res.data))
      .catch((e) => console.error(e))
      .finally(() => setLoading(false));
  }, [sessionId]);

  if (loading) {
    return (
      <div style={{ padding: 24, textAlign: 'center' }}>
        {/* PredictionResult/WorkflowSessionDetail에 운송방식 필드가 없어 현재는 항상 기본값(배)으로 표시된다.
            추후 백엔드가 transportMode를 내려주면 그 값을 그대로 넘기면 된다. */}
        <TransportLoadingAnimation />
        <div>Prediction Agent 실행 중...</div>
      </div>
    );
  }
  if (!result) return <div style={{ padding: 24 }}>예측 결과를 불러오지 못했습니다.</div>;

  const color = RISK_COLOR[result.riskLevel || 'low'] || '#616161';

  return (
    <div style={{ maxWidth: 720, margin: '0 auto', padding: 24 }}>
      <h2 style={{ marginBottom: 16 }}>Step 3. Prediction Agent 결과</h2>

      <div style={{ background: 'white', borderRadius: 8, padding: 24, marginBottom: 20, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 16, marginBottom: 20 }}>
          <div style={{ fontSize: 32, fontWeight: 700, color }}>{result.riskScore ?? '-'}점</div>
          <div style={{ padding: '4px 12px', borderRadius: 12, background: color, color: 'white', fontSize: 13, fontWeight: 600 }}>
            위험도: {result.riskLevel?.toUpperCase()}
          </div>
        </div>

        <Row label="예상 통관 기간" value={result.expectedDuration || '-'} />
        <Row label="총 이슈 수" value={`${result.totalIssues ?? 0}건`} />
        <Row label="높음 심각도" value={`${result.highSeverityCount ?? 0}건`} />
        <Row label="중간 심각도" value={`${result.mediumSeverityCount ?? 0}건`} />

        {result.reasons.length > 0 && (
          <div style={{ marginTop: 16 }}>
            <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 6 }}>위험 원인</div>
            <ul style={{ paddingLeft: 20, fontSize: 13, color: '#555' }}>
              {result.reasons.map((r, i) => <li key={i}>{r}</li>)}
            </ul>
          </div>
        )}
      </div>

      <button onClick={() => navigate(`/sessions/${sessionId}/report`)} style={primaryBtn}>
        다음: 최종 보고서 생성 →
      </button>
    </div>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div style={{ display: 'flex', justifyContent: 'space-between', padding: '6px 0', borderBottom: '1px solid #f0f0f0', fontSize: 13 }}>
      <span style={{ color: '#666' }}>{label}</span>
      <span style={{ fontWeight: 600 }}>{value}</span>
    </div>
  );
}

const primaryBtn: React.CSSProperties = { padding: '12px 24px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
