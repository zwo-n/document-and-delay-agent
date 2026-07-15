import React from 'react';
import { useNavigate, useParams } from 'react-router-dom';

/**
 * Step2-2 결정 화면. 필드별 수정은 검토 결과 화면(ReviewResultPage)의 "수정" 버튼에서 바로
 * 처리하므로, 여기서는 수정이 끝난 뒤 두 가지 선택만 하면 된다:
 * - 검토 결과를 다시 확인 (방금 고친 내용이 반영됐는지)
 * - 그대로 진행 (Prediction Agent로 이동)
 */
export default function RevisionDecisionPage() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const navigate = useNavigate();

  return (
    <div style={{ maxWidth: 720, margin: '0 auto', padding: 24 }}>
      <h2 style={{ marginBottom: 16 }}>Step 2-2. 다음 단계 선택</h2>

      <section style={card}>
        <h3 style={{ fontSize: 15, marginBottom: 12 }}>검토 결과 다시 확인</h3>
        <p style={{ fontSize: 13, color: '#666', marginBottom: 12 }}>
          이전 화면에서 이슈를 수정했다면, 그 내용이 반영된 최신 검토 결과를 다시 볼 수 있습니다.
        </p>
        <button onClick={() => navigate(`/sessions/${sessionId}/review`)} style={secondaryBtn}>
          ← 검토 결과로 돌아가기
        </button>
      </section>

      <section style={card}>
        <h3 style={{ fontSize: 15, marginBottom: 12 }}>그대로 진행</h3>
        <p style={{ fontSize: 13, color: '#666', marginBottom: 12 }}>
          현재 검토 결과를 그대로 확정하고 Prediction Agent(지연 위험도 예측)로 진행합니다.
        </p>
        <button onClick={() => navigate(`/sessions/${sessionId}/prediction`)} style={primaryBtn}>
          그대로 진행 →
        </button>
      </section>
    </div>
  );
}

const card: React.CSSProperties = { background: 'white', borderRadius: 8, padding: 20, marginBottom: 20, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' };
const primaryBtn: React.CSSProperties = { padding: '12px 24px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
const secondaryBtn: React.CSSProperties = { padding: '10px 20px', background: '#616161', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 13 };
