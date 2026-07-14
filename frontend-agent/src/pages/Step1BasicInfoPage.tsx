import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { createSession, uploadDocument } from '../api/client';
import type { WorkflowSessionCreateData } from '../types';

const DOCUMENT_TYPE_OPTIONS = ['Commercial Invoice', 'Packing List', 'Certificate of Origin', 'Manufacturer Certificate', '기타'];

export default function Step1BasicInfoPage() {
  const navigate = useNavigate();
  const [form, setForm] = useState<WorkflowSessionCreateData>({
    title: '', exportCountry: '', importCountry: '', itemName: '', hsCode: '',
    productDescription: '', quantity: undefined, unit: '', totalPrice: undefined, currency: 'USD',
    originCountry: '', transportMode: '', departurePort: '', arrivalPort: '',
    exporterInfo: '', importerInfo: '', notes: '',
  });
  // 수출자/수입자 정보는 백엔드에 JSON 문자열로 저장되므로, 입력은 이름/주소/연락처로 따로 받고 제출 시 합친다.
  const [exporter, setExporter] = useState({ name: '', address: '', contact: '' });
  const [importer, setImporter] = useState({ name: '', address: '', contact: '' });
  const [files, setFiles] = useState<{ file: File; documentType: string }[]>([]);
  const [submitting, setSubmitting] = useState(false);

  const update = (key: keyof WorkflowSessionCreateData, value: any) => setForm((prev) => ({ ...prev, [key]: value }));

  const addFile = (file: File) => setFiles((prev) => [...prev, { file, documentType: DOCUMENT_TYPE_OPTIONS[0] }]);
  const removeFile = (idx: number) => setFiles((prev) => prev.filter((_, i) => i !== idx));
  const updateFileType = (idx: number, documentType: string) =>
    setFiles((prev) => prev.map((f, i) => (i === idx ? { ...f, documentType } : f)));

  const handleSubmit = async () => {
    if (!form.title || !form.exportCountry || !form.importCountry || !form.itemName) {
      alert('제목, 수출국, 수입국, 품목은 필수입니다.');
      return;
    }
    setSubmitting(true);
    try {
      const payload: WorkflowSessionCreateData = {
        ...form,
        exporterInfo: exporter.name || exporter.address || exporter.contact ? JSON.stringify(exporter) : '',
        importerInfo: importer.name || importer.address || importer.contact ? JSON.stringify(importer) : '',
      };
      const res = await createSession(payload);
      const sessionId = res.data.sessionId;

      for (const { file, documentType } of files) {
        await uploadDocument(sessionId, file, documentType);
      }

      navigate(`/sessions/${sessionId}/progress`);
    } catch (e) {
      console.error(e);
      alert('세션 생성에 실패했습니다.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div style={{ maxWidth: 720, margin: '0 auto', padding: 24 }}>
      <h2 style={{ marginBottom: 16 }}>Step 1. 기본정보 입력 + 서류 업로드</h2>

      <section style={card}>
        <h3 style={sectionTitle}>기본정보</h3>
        <div style={grid2}>
          <Field label="제목 *"><input style={input} value={form.title} onChange={(e) => update('title', e.target.value)} /></Field>
          <Field label="품목 *"><input style={input} value={form.itemName} onChange={(e) => update('itemName', e.target.value)} /></Field>
          <Field label="수출국 *"><input style={input} value={form.exportCountry} onChange={(e) => update('exportCountry', e.target.value)} /></Field>
          <Field label="수입국 *"><input style={input} value={form.importCountry} onChange={(e) => update('importCountry', e.target.value)} /></Field>
          <Field label="HS Code"><input style={input} value={form.hsCode} onChange={(e) => update('hsCode', e.target.value)} /></Field>
          <Field label="원산지"><input style={input} value={form.originCountry} onChange={(e) => update('originCountry', e.target.value)} /></Field>
          <Field label="수량"><input type="number" style={input} value={form.quantity ?? ''} onChange={(e) => update('quantity', Number(e.target.value))} /></Field>
          <Field label="단위"><input style={input} value={form.unit} onChange={(e) => update('unit', e.target.value)} /></Field>
          <Field label="총액"><input type="number" style={input} value={form.totalPrice ?? ''} onChange={(e) => update('totalPrice', Number(e.target.value))} /></Field>
          <Field label="통화"><input style={input} value={form.currency} onChange={(e) => update('currency', e.target.value)} /></Field>
        </div>
        <div style={{ marginTop: 12 }}>
          <Field label="제품 설명 (생성될 서류의 상세 품목 정보로 그대로 쓰입니다)">
            <textarea style={{ ...input, resize: 'vertical' }} rows={2} value={form.productDescription}
              onChange={(e) => update('productDescription', e.target.value)} />
          </Field>
        </div>
      </section>

      <section style={card}>
        <h3 style={sectionTitle}>운송 정보</h3>
        <div style={grid2}>
          <Field label="운송 방식"><input style={input} placeholder="해상/항공" value={form.transportMode} onChange={(e) => update('transportMode', e.target.value)} /></Field>
          <Field label="출발항"><input style={input} value={form.departurePort} onChange={(e) => update('departurePort', e.target.value)} /></Field>
          <Field label="도착항"><input style={input} value={form.arrivalPort} onChange={(e) => update('arrivalPort', e.target.value)} /></Field>
        </div>
      </section>

      <section style={card}>
        <h3 style={sectionTitle}>수출자 / 수입자 정보</h3>
        <p style={{ fontSize: 12, color: '#888', marginBottom: 12 }}>
          여기 입력한 정보가 Commercial Invoice, Packing List 등 생성되는 서류에 그대로 채워집니다.
        </p>
        <div style={grid2}>
          <div>
            <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 8 }}>수출자</div>
            <Field label="회사명"><input style={input} value={exporter.name} onChange={(e) => setExporter({ ...exporter, name: e.target.value })} /></Field>
            <Field label="주소"><input style={input} value={exporter.address} onChange={(e) => setExporter({ ...exporter, address: e.target.value })} /></Field>
            <Field label="연락처"><input style={input} value={exporter.contact} onChange={(e) => setExporter({ ...exporter, contact: e.target.value })} /></Field>
          </div>
          <div>
            <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 8 }}>수입자</div>
            <Field label="회사명"><input style={input} value={importer.name} onChange={(e) => setImporter({ ...importer, name: e.target.value })} /></Field>
            <Field label="주소"><input style={input} value={importer.address} onChange={(e) => setImporter({ ...importer, address: e.target.value })} /></Field>
            <Field label="연락처"><input style={input} value={importer.contact} onChange={(e) => setImporter({ ...importer, contact: e.target.value })} /></Field>
          </div>
        </div>
      </section>

      <section style={card}>
        <h3 style={sectionTitle}>현재 준비한 서류 업로드</h3>
        <input type="file" onChange={(e) => e.target.files?.[0] && addFile(e.target.files[0])} />
        {files.length > 0 && (
          <table style={{ width: '100%', marginTop: 12, borderCollapse: 'collapse' }}>
            <tbody>
              {files.map((f, idx) => (
                <tr key={idx} style={{ borderBottom: '1px solid #eee' }}>
                  <td style={{ padding: '6px 4px', fontSize: 13 }}>{f.file.name}</td>
                  <td style={{ padding: '6px 4px' }}>
                    <select value={f.documentType} onChange={(e) => updateFileType(idx, e.target.value)} style={{ fontSize: 12 }}>
                      {DOCUMENT_TYPE_OPTIONS.map((t) => <option key={t} value={t}>{t}</option>)}
                    </select>
                  </td>
                  <td style={{ padding: '6px 4px' }}>
                    <button onClick={() => removeFile(idx)} style={{ fontSize: 12, color: '#c62828', background: 'none', border: 'none', cursor: 'pointer' }}>삭제</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      <button onClick={handleSubmit} disabled={submitting} style={primaryBtn}>
        {submitting ? '처리 중...' : 'Document Agent 실행 →'}
      </button>
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <label style={{ display: 'block', fontSize: 12, color: '#666', marginBottom: 4 }}>{label}</label>
      {children}
    </div>
  );
}

const card: React.CSSProperties = { background: 'white', borderRadius: 8, padding: 20, marginBottom: 20, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' };
const sectionTitle: React.CSSProperties = { fontSize: 15, marginBottom: 14 };
const grid2: React.CSSProperties = { display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 };
const input: React.CSSProperties = { width: '100%', padding: '8px 10px', border: '1px solid #ccc', borderRadius: 4, fontSize: 13 };
const primaryBtn: React.CSSProperties = { padding: '12px 24px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };
