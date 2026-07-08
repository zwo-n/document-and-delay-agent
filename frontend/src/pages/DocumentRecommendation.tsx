import React, { useState } from 'react';
import { recommendDocuments } from '../api/client';
import type { RequiredDocument } from '../types';

export default function DocumentRecommendation({ caseId }: { caseId: number }) {
  const [docs, setDocs] = useState<RequiredDocument[]>([]);
  const [loading, setLoading] = useState(false);
  const [done, setDone] = useState(false);

  const handleRecommend = async () => {
    setLoading(true);
    try {
      const res = await recommendDocuments(caseId);
      setDocs(res.data);
      setDone(true);
    } catch (e: any) { alert('추천 실패: ' + (e.response?.data?.detail || '')); }
    finally { setLoading(false); }
  };

  return (
    <div>
      <h3>필요 서류 추천</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>수출국, 수입국, 품목, HS Code를 기준으로 필요한 서류 목록을 추천합니다.</p>
      <button onClick={handleRecommend} disabled={loading} style={btn}>{loading ? '분석 중...' : '서류 추천 실행'}</button>

      {done && docs.length > 0 && (
        <table style={{ width: '100%', borderCollapse: 'collapse', marginTop: 20 }}>
          <thead><tr style={{ background: '#f5f5f5', borderBottom: '2px solid #ddd' }}>
            <th style={th}>서류 유형</th><th style={th}>필수</th><th style={th}>사유</th><th style={th}>근거 규정</th>
          </tr></thead>
          <tbody>{docs.map(d => (
            <tr key={d.id} style={{ borderBottom: '1px solid #eee' }}>
              <td style={td}><strong>{d.document_type}</strong></td>
              <td style={td}>{d.required ? '✅ 필수' : '선택'}</td>
              <td style={td}>{d.reason}</td>
              <td style={{ ...td, fontSize: 12, color: '#888' }}>{d.regulation_reference}</td>
            </tr>
          ))}</tbody>
        </table>
      )}
    </div>
  );
}

const btn: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer' };
const th: React.CSSProperties = { padding: '10px 12px', textAlign: 'left', fontSize: 13 };
const td: React.CSSProperties = { padding: '10px 12px', fontSize: 13 };
