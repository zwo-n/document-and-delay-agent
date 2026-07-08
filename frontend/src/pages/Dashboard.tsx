import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { exportCasesAPI } from '../api/client';
import type { ExportCase } from '../types';

const STATUS_CONFIG: Record<string, { label: string; color: string; bg: string }> = {
  draft: { label: '작성 중', color: '#616161', bg: '#eeeeee' },
  review_pending: { label: '검토 대기', color: '#e65100', bg: '#fff3e0' },
  review_completed: { label: '검토 완료', color: '#1565c0', bg: '#e3f2fd' },
  needs_correction: { label: '수정 필요', color: '#c62828', bg: '#ffebee' },
  customs_cleared: { label: '통관 완료', color: '#2e7d32', bg: '#e8f5e9' },
};

export default function Dashboard() {
  const [cases, setCases] = useState<ExportCase[]>([]);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  useEffect(() => { loadCases(); }, []);

  const loadCases = async () => {
    try {
      const res = await exportCasesAPI.list();
      setCases(res.data);
    } catch (e) { console.error(e); }
    finally { setLoading(false); }
  };

  return (
    <div style={{ maxWidth: 1000, margin: '32px auto', padding: '0 24px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 24 }}>
        <h2>수출 건 목록</h2>
        <button onClick={() => navigate('/cases/new')} style={btnPrimary}>
          + 새 수출 건 생성
        </button>
      </div>

      {loading ? <p>로딩 중...</p> : cases.length === 0 ? (
        <div style={{ textAlign: 'center', padding: 60, color: '#666' }}>
          <p style={{ fontSize: 18 }}>등록된 수출 건이 없습니다.</p>
          <p>위 버튼을 눌러 새 수출 건을 생성해보세요.</p>
        </div>
      ) : (
        <table style={{ width: '100%', borderCollapse: 'collapse', background: 'white', borderRadius: 8, overflow: 'hidden', boxShadow: '0 1px 3px rgba(0,0,0,0.1)' }}>
          <thead>
            <tr style={{ background: '#fafafa', borderBottom: '2px solid #eee' }}>
              <th style={th}>제목</th>
              <th style={th}>수출국 → 수입국</th>
              <th style={th}>품목</th>
              <th style={th}>상태</th>
              <th style={th}>생성일</th>
            </tr>
          </thead>
          <tbody>
            {cases.map(c => {
              const st = STATUS_CONFIG[c.status] || STATUS_CONFIG.draft;
              return (
                <tr key={c.id} onClick={() => navigate(`/cases/${c.id}`)} style={{ cursor: 'pointer', borderBottom: '1px solid #f0f0f0' }}>
                  <td style={td}><strong>{c.title}</strong></td>
                  <td style={td}>{c.export_country} → {c.import_country}</td>
                  <td style={td}>{c.item_name}</td>
                  <td style={td}>
                    <span style={{ padding: '4px 10px', borderRadius: 12, fontSize: 12, fontWeight: 600, color: st.color, background: st.bg }}>{st.label}</span>
                  </td>
                  <td style={{ ...td, color: '#888', fontSize: 13 }}>{c.created_at?.split('T')[0]}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
    </div>
  );
}

const btnPrimary: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 6, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
const th: React.CSSProperties = { padding: '12px 16px', textAlign: 'left', fontSize: 13, color: '#555' };
const td: React.CSSProperties = { padding: '12px 16px', fontSize: 14 };
