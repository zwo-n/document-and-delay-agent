import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { exportCasesAPI } from '../api/client';
import type { ExportCaseCreateData } from '../types';

export default function ExportCaseCreate() {
  const navigate = useNavigate();
  const [loading, setLoading] = useState(false);
  const [form, setForm] = useState<ExportCaseCreateData>({
    title: '', export_country: '', import_country: '', item_name: '',
    hs_code: '', product_description: '', quantity: undefined, unit: '',
    total_price: undefined, currency: 'USD', origin_country: '',
    transport_mode: '', departure_port: '', arrival_port: '',
    exporter_info: '', importer_info: '', notes: '',
  });

  const set = (field: string, value: any) => setForm({ ...form, [field]: value });

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    try {
      const res = await exportCasesAPI.create(form);
      navigate(`/cases/${res.data.id}`);
    } catch (err: any) {
      alert(err.response?.data?.detail || '생성 실패');
    } finally { setLoading(false); }
  };

  // 데모 데이터 자동 채우기
  const fillDemo = () => {
    setForm({
      title: '한국→일본 화장품 수출 건',
      export_country: '한국',
      import_country: '일본',
      item_name: '보습 크림 (Moisturizing Cream)',
      hs_code: '3304.99',
      product_description: '히알루론산 함유 보습 크림, 50ml, 유리병 포장',
      quantity: 1000,
      unit: 'EA',
      total_price: 15000,
      currency: 'USD',
      origin_country: '',  // 일부러 비워둠 (검토에서 탐지 테스트)
      transport_mode: '해상',
      departure_port: '부산항',
      arrival_port: '도쿄항',
      exporter_info: JSON.stringify({ name: 'ABC 코스메틱스', address: '서울시 강남구 테헤란로 123', contact: '+82-2-1234-5678' }),
      importer_info: JSON.stringify({ name: 'XYZ Beauty Inc.', address: 'Tokyo, Shibuya-ku, 1-2-3', contact: '+81-3-9876-5432' }),
      notes: '데모 시나리오: 원산지 정보 누락 상태로 생성',
    });
  };

  return (
    <div style={{ maxWidth: 800, margin: '32px auto', padding: '0 24px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 24 }}>
        <h2>새 수출 건 등록</h2>
        <button onClick={fillDemo} style={{ padding: '8px 16px', background: '#ff6f00', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 13 }}>
          🎯 데모 데이터 채우기
        </button>
      </div>

      <form onSubmit={handleSubmit} style={{ background: 'white', padding: 24, borderRadius: 8, boxShadow: '0 1px 3px rgba(0,0,0,0.1)' }}>
        <Field label="제목 *" value={form.title} onChange={v => set('title', v)} required placeholder="예: 한국→일본 화장품 수출 건" />

        <div style={row}>
          <Field label="수출국 *" value={form.export_country} onChange={v => set('export_country', v)} required placeholder="한국" />
          <Field label="수입국 *" value={form.import_country} onChange={v => set('import_country', v)} required placeholder="일본" />
        </div>

        <div style={row}>
          <Field label="품목명 *" value={form.item_name} onChange={v => set('item_name', v)} required placeholder="보습 크림" />
          <Field label="HS Code" value={form.hs_code || ''} onChange={v => set('hs_code', v)} placeholder="3304.99" />
        </div>

        <Field label="제품 설명" value={form.product_description || ''} onChange={v => set('product_description', v)} placeholder="상세 설명" textarea />

        <div style={row}>
          <Field label="수량" value={String(form.quantity || '')} onChange={v => set('quantity', v ? parseInt(v) : undefined)} placeholder="1000" type="number" />
          <Field label="단위" value={form.unit || ''} onChange={v => set('unit', v)} placeholder="EA, KG, BOX 등" />
          <Field label="총 가격" value={String(form.total_price || '')} onChange={v => set('total_price', v ? parseFloat(v) : undefined)} placeholder="15000" type="number" />
          <Field label="통화" value={form.currency || ''} onChange={v => set('currency', v)} placeholder="USD" />
        </div>

        <div style={row}>
          <Field label="원산지" value={form.origin_country || ''} onChange={v => set('origin_country', v)} placeholder="한국" />
          <Field label="운송 방식" value={form.transport_mode || ''} onChange={v => set('transport_mode', v)} placeholder="해상/항공" />
        </div>

        <div style={row}>
          <Field label="출발항" value={form.departure_port || ''} onChange={v => set('departure_port', v)} placeholder="부산항" />
          <Field label="도착항" value={form.arrival_port || ''} onChange={v => set('arrival_port', v)} placeholder="도쿄항" />
        </div>

        <Field label="수출자 정보 (JSON)" value={form.exporter_info || ''} onChange={v => set('exporter_info', v)} placeholder='{"name":"...", "address":"...", "contact":"..."}' textarea />
        <Field label="수입자 정보 (JSON)" value={form.importer_info || ''} onChange={v => set('importer_info', v)} placeholder='{"name":"...", "address":"...", "contact":"..."}' textarea />
        <Field label="비고" value={form.notes || ''} onChange={v => set('notes', v)} placeholder="메모" textarea />

        <div style={{ display: 'flex', gap: 12, marginTop: 20 }}>
          <button type="submit" disabled={loading} style={{ padding: '12px 32px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 6, cursor: 'pointer', fontSize: 15 }}>
            {loading ? '생성 중...' : '수출 건 등록'}
          </button>
          <button type="button" onClick={() => navigate('/')} style={{ padding: '12px 24px', background: '#eee', border: 'none', borderRadius: 6, cursor: 'pointer' }}>취소</button>
        </div>
      </form>
    </div>
  );
}

function Field({ label, value, onChange, placeholder, required, type, textarea }: any) {
  const props = { value, onChange: (e: any) => onChange(e.target.value), placeholder, required, style: inputStyle };
  return (
    <div style={{ flex: 1, marginBottom: 16 }}>
      <label style={{ fontSize: 13, fontWeight: 600, color: '#333', display: 'block', marginBottom: 4 }}>{label}</label>
      {textarea ? <textarea {...props} rows={3} style={{ ...inputStyle, resize: 'vertical' as any }} /> : <input type={type || 'text'} {...props} />}
    </div>
  );
}

const row: React.CSSProperties = { display: 'flex', gap: 16 };
const inputStyle: React.CSSProperties = { width: '100%', padding: '8px 12px', border: '1px solid #ddd', borderRadius: 4, fontSize: 14 };
