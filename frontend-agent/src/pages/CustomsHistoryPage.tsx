import React, { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { createCustomsHistory, getCustomsHistory } from '../api/client';
import type { CustomsHistory } from '../types';

/**
 * Step4(최종 보고서) 완료 후, 실제 통관 결과를 기입하는 화면.
 * 목록(SessionListPage)의 "통관 이력 기입" 버튼에서 진입한다.
 * 이미 기입된 이력이 있으면 조회 화면으로, 없으면 입력 폼으로 보여준다 (수정도 같은 폼 재제출로 처리).
 */
export default function CustomsHistoryPage() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const navigate = useNavigate();
  const [history, setHistory] = useState<CustomsHistory | null>(null);
  const [editing, setEditing] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  const [form, setForm] = useState({
    submittedAt: '', clearedAt: '', actualDurationDays: '',
    hasCorrectionRequest: false, correctionReason: '', rejected: false, memo: '',
  });

  useEffect(() => {
    if (!sessionId) return;
    getCustomsHistory(sessionId)
      .then((res) => {
        if (res.data) {
          setHistory(res.data);
          setForm({
            submittedAt: res.data.submittedAt || '',
            clearedAt: res.data.clearedAt || '',
            actualDurationDays: res.data.actualDurationDays != null ? String(res.data.actualDurationDays) : '',
            hasCorrectionRequest: res.data.hasCorrectionRequest,
            correctionReason: res.data.correctionReason || '',
            rejected: res.data.rejected,
            memo: res.data.memo || '',
          });
        }
      })
      .catch((e) => console.error(e))
      .finally(() => setLoading(false));
  }, [sessionId]);

  const set = (field: keyof typeof form, value: any) => setForm((prev) => ({ ...prev, [field]: value }));

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!sessionId) return;
    setSaving(true);
    try {
      const res = await createCustomsHistory(sessionId, {
        submittedAt: form.submittedAt || null,
        clearedAt: form.clearedAt || null,
        actualDurationDays: form.actualDurationDays ? parseInt(form.actualDurationDays, 10) : null,
        hasCorrectionRequest: form.hasCorrectionRequest,
        correctionReason: form.hasCorrectionRequest ? form.correctionReason : null,
        rejected: form.rejected,
        memo: form.memo || null,
      });
      setHistory(res.data);
      setEditing(false);
    } catch (e) {
      console.error(e);
      alert('통관 결과 저장에 실패했습니다.');
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <div style={{ padding: 24 }}>불러오는 중...</div>;

  if (history && !editing) {
    return (
      <div style={{ maxWidth: 600, margin: '0 auto', padding: 24 }}>
        <h2 style={{ marginBottom: 8 }}>통관 이력</h2>
        <p style={{ color: '#666', fontSize: 13, marginBottom: 20 }}>
          기입된 실제 통관 결과입니다. 이 정보는 이후 유사 건의 지연 위험도 예측에 참고됩니다.
        </p>

        <section style={card}>
          <Row label="실제 제출일" value={history.submittedAt || '-'} />
          <Row label="실제 통관 완료일" value={history.clearedAt || '-'} />
          <Row label="실제 소요 일수" value={history.actualDurationDays != null ? `${history.actualDurationDays}일` : '-'} />
          <Row label="보완 요청" value={history.hasCorrectionRequest ? `있음 - ${history.correctionReason || ''}` : '없음'} />
          <Row label="반려 여부" value={history.rejected ? '반려됨' : '아니오'} />
          <Row label="메모" value={history.memo || '-'} />
        </section>

        <div style={{ display: 'flex', gap: 8 }}>
          <button onClick={() => setEditing(true)} style={secondaryBtn}>수정하기</button>
          <button onClick={() => navigate('/')} style={primaryBtn}>목록으로</button>
        </div>
      </div>
    );
  }

  return (
    <div style={{ maxWidth: 600, margin: '0 auto', padding: 24 }}>
      <h2 style={{ marginBottom: 8 }}>통관 이력 기입</h2>
      <p style={{ color: '#666', fontSize: 13, marginBottom: 20 }}>
        통관이 완료된 후 실제 결과를 입력하세요. 이 정보는 이후 유사 건의 지연 위험도 예측 정확도를 높이는 데 쓰입니다.
      </p>

      <form onSubmit={handleSubmit}>
        <section style={card}>
          <Field label="실제 제출일">
            <input type="date" value={form.submittedAt} onChange={(e) => set('submittedAt', e.target.value)} style={input} />
          </Field>
          <Field label="실제 통관 완료일">
            <input type="date" value={form.clearedAt} onChange={(e) => set('clearedAt', e.target.value)} style={input} />
          </Field>
          <Field label="실제 소요 일수">
            <input type="number" min={0} value={form.actualDurationDays} onChange={(e) => set('actualDurationDays', e.target.value)} style={input} />
          </Field>

          <div style={{ marginBottom: 12 }}>
            <label style={{ fontSize: 13, display: 'flex', alignItems: 'center', gap: 6 }}>
              <input type="checkbox" checked={form.hasCorrectionRequest} onChange={(e) => set('hasCorrectionRequest', e.target.checked)} />
              보완 요청이 있었음
            </label>
          </div>
          {form.hasCorrectionRequest && (
            <Field label="보완 요청 사유">
              <input value={form.correctionReason} onChange={(e) => set('correctionReason', e.target.value)} style={input} />
            </Field>
          )}

          <div style={{ marginBottom: 12 }}>
            <label style={{ fontSize: 13, display: 'flex', alignItems: 'center', gap: 6 }}>
              <input type="checkbox" checked={form.rejected} onChange={(e) => set('rejected', e.target.checked)} />
              반려됨
            </label>
          </div>

          <Field label="메모">
            <textarea rows={3} value={form.memo} onChange={(e) => set('memo', e.target.value)} style={{ ...input, resize: 'vertical' }} />
          </Field>
        </section>

        <div style={{ display: 'flex', gap: 8 }}>
          <button type="submit" disabled={saving} style={primaryBtn}>{saving ? '저장 중...' : '결과 저장'}</button>
          {history && <button type="button" onClick={() => setEditing(false)} style={secondaryBtn}>취소</button>}
          {!history && <button type="button" onClick={() => navigate('/')} style={secondaryBtn}>나중에 하기</button>}
        </div>
      </form>
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div style={{ marginBottom: 14 }}>
      <label style={{ display: 'block', fontSize: 12, color: '#666', marginBottom: 4 }}>{label}</label>
      {children}
    </div>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div style={{ display: 'flex', justifyContent: 'space-between', padding: '8px 0', borderBottom: '1px solid #f0f0f0', fontSize: 13 }}>
      <span style={{ color: '#666' }}>{label}</span>
      <span style={{ fontWeight: 600 }}>{value}</span>
    </div>
  );
}

const card: React.CSSProperties = { background: 'white', borderRadius: 8, padding: 20, marginBottom: 16, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' };
const input: React.CSSProperties = { width: '100%', padding: '8px 10px', border: '1px solid #ccc', borderRadius: 4, fontSize: 13 };
const primaryBtn: React.CSSProperties = { padding: '12px 24px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
const secondaryBtn: React.CSSProperties = { padding: '12px 24px', background: '#eee', color: '#333', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
