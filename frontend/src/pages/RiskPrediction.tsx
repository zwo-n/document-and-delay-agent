import React, { useState } from 'react';
import { predictRisk } from '../api/client';
import type { RiskPrediction as RiskType } from '../types';

const RISK_STYLE: Record<string, { label: string; color: string; bg: string }> = {
  low: { label: '낮음', color: '#2e7d32', bg: '#e8f5e9' },
  medium: { label: '중간', color: '#e65100', bg: '#fff3e0' },
  high: { label: '높음', color: '#c62828', bg: '#ffebee' },
};

export default function RiskPrediction({ caseId }: { caseId: string }) {
  const [risk, setRisk] = useState<RiskType | null>(null);
  const [loading, setLoading] = useState(false);

  const handlePredict = async () => {
    setLoading(true);
    try { const res = await predictRisk(caseId); setRisk(res.data); }
    catch { alert('예측 실패'); }
    finally { setLoading(false); }
  };

  const rs = risk ? RISK_STYLE[risk.risk_level] : null;

  return (
    <div>
      <h3>지연 위험도 예측</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>검토 결과와 과거 이력을 기반으로 통관 지연 위험도를 예측합니다.</p>
      <p style={{ fontSize: 11, color: '#999', marginBottom: 16 }}>※ 이 기능은 보조 기능입니다. 메인 기능은 서류 작성과 검토입니다.</p>
      <button onClick={handlePredict} disabled={loading} style={btn}>{loading ? '분석 중...' : '위험도 예측 실행'}</button>

      {risk && rs && (
        <div style={{ marginTop: 24 }}>
          <div style={{ display: 'flex', gap: 24, marginBottom: 20 }}>
            <div style={{ padding: 20, borderRadius: 8, background: rs.bg, textAlign: 'center', minWidth: 140 }}>
              <p style={{ fontSize: 12, color: '#666' }}>위험 등급</p>
              <p style={{ fontSize: 28, fontWeight: 700, color: rs.color }}>{rs.label}</p>
            </div>
            <div style={{ padding: 20, borderRadius: 8, background: '#f5f5f5', textAlign: 'center', minWidth: 140 }}>
              <p style={{ fontSize: 12, color: '#666' }}>위험 점수</p>
              <p style={{ fontSize: 28, fontWeight: 700 }}>{risk.risk_score}점</p>
            </div>
            <div style={{ padding: 20, borderRadius: 8, background: '#f5f5f5', textAlign: 'center', minWidth: 180 }}>
              <p style={{ fontSize: 12, color: '#666' }}>예상 소요 시간</p>
              <p style={{ fontSize: 16, fontWeight: 600, marginTop: 8 }}>{risk.expected_duration}</p>
            </div>
          </div>

          {risk.reasons.length > 0 && (
            <div style={{ marginBottom: 16 }}>
              <h4 style={{ fontSize: 14, marginBottom: 8 }}>예상 원인</h4>
              <ul style={{ paddingLeft: 20 }}>{risk.reasons.map((r, i) => <li key={i} style={{ fontSize: 13, marginBottom: 4 }}>{r}</li>)}</ul>
            </div>
          )}

          <div style={{ fontSize: 12, color: '#888' }}>총 이슈: {risk.total_issues}건 (높음: {risk.high_severity_count}, 중간: {risk.medium_severity_count})</div>
        </div>
      )}
    </div>
  );
}

const btn: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer' };
