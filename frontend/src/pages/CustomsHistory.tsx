import React, { useState, useEffect } from 'react';
import { createCustomsHistory, getCustomsHistory } from '../api/client';
import type { CustomsHistory } from '../types';

export default function CustomsHistoryPage({ caseId }: { caseId: number }) {
  const [history, setHistory] = useState<CustomsHistory | null>(null);
  const [loading, setLoading] = useState(false);
  const [form, setForm] = useState({
    submitted_at: '', cleared_at: '', actual_duration_days: '',
    has_correction_request: false, correction_reason: '', rejected: false, memo: '',
  });

  useEffect(() => { loadHistory(); }, [caseId]);

  const loadHistory = async () => {
    try { const res = await getCustomsHistory(caseId); if (res.data) setHistory(res.data); } catch {}
  };

  const set = (field: string, value: any) => setForm({ ...form, [field]: value });

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    try {
      const data = {
        ...form,
        actual_duration_days: form.actual_duration_days ? parseInt(form.actual_duration_days) : null,
        submitted_at: form.submitted_at || null,
        cleared_at: form.cleared_at || null,
      };
      await createCustomsHistory(caseId, data);
      loadHistory();
    } catch { alert('저장 실패'); }
    finally { setLoading(false); }
  };

  if (history) {
    return (
      <div>
        <h3>통관 결과 (입력 완료)</h3>
        <div style={{ background: '#e8f5e9', padding: 16, borderRadius: 8, marginTop: 16 }}>
          <p><strong>제출일:</strong> {history.submitted_at || '-'}</p>
          <p><strong>통관 완료일:</strong> {history.cleared_at || '-'}</p>
          <p><strong>실제 소요 일수:</strong> {history.actual_duration_days ?? '-'}일</p>
          <p><strong>보완 요청:</strong> {history.has_correction_request ? `예 - ${history.correction_reason}` : '없음'}</p>
          <p><strong>반려:</strong> {history.rejected ? '예' : '아니오'}</p>
          <p><strong>메모:</strong> {history.memo || '-'}</p>
        </div>
      </div>
    );
  }

  return (
    <div>
      <h3>실제 통관 결과 입력</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>통관 완료 후 실제 결과를 입력합니다. 이 정보는 다음 유사 건에서 참고됩니다.</p>

      <form onSubmit={handleSubmit} style={{ maxWidth: 500 }}>
        <Inp label="실제 제출일" type="date" value={form.submitted_at} onChange={v => set('submitted_at', v)} />
        <Inp label="실제 통관 완료일" type="date" value={form.cleared_at} onChange={v => set('cleared_at', v)} />
        <Inp label="실제 소요 일수" type="number" value={form.actual_duration_days} onChange={v => set('actual_duration_days', v)} />

        <div style={{ marginBottom: 12 }}>
          <label style={{ fontSize: 13 }}><input type="checkbox" checked={form.has_correction_request} onChange={e => set('has_correction_request', e.target.checked)} /> 보완 요청 있었음</label>
        </div>
        {form.has_correction_request && <Inp label="보완 요청 사유" value={form.correction_reason} onChange={v => set('correction_reason', v)} />}

        <div style={{ marginBottom: 12 }}>
          <label style={{ fontSize: 13 }}><input type="checkbox" checked={form.rejected} onChange={e => set('rejected', e.target.checked)} /> 반려됨</label>
        </div>

        <Inp label="메모" value={form.memo} onChange={v => set('memo', v)} />

        <button type="submit" disabled={loading} style={{ padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', marginTop: 8 }}>
          {loading ? '저장 중...' : '결과 저장'}
        </button>
      </form>
    </div>
  );
}

function Inp({ label, value, onChange, type }: any) {
  return (
    <div style={{ marginBottom: 12 }}>
      <label style={{ fontSize: 13, display: 'block', marginBottom: 4 }}>{label}</label>
      <input type={type || 'text'} value={value} onChange={e => onChange(e.target.value)} style={{ width: '100%', padding: '8px 12px', border: '1px solid #ddd', borderRadius: 4, fontSize: 14 }} />
    </div>
  );
}
