import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { createSession, uploadDocument } from '../api/client';
import type { WorkflowSessionCreateData } from '../types';
import FileDropzone from '../components/FileDropzone';

const DOCUMENT_TYPE_OPTIONS = ['Commercial Invoice', 'Packing List', 'Certificate of Origin', 'Manufacturer Certificate', '기타'];

/**
 * "업로드하기"를 선택했을 때 보여주는 화면. createSession API가 title/exportCountry/
 * importCountry/itemName을 필수로 받기 때문에, 업로드 전에 최소 식별 정보만 먼저 받는다.
 * (상세 정보 입력은 InputFormPage 쪽 흐름이 담당한다.)
 */
export default function UploadPage() {
  const navigate = useNavigate();
  const [identity, setIdentity] = useState({ title: '', exportCountry: '', importCountry: '', itemName: '' });
  const [files, setFiles] = useState<{ file: File; documentType: string }[]>([]);
  const [submitting, setSubmitting] = useState(false);

  const updateIdentity = (key: keyof typeof identity, value: string) => setIdentity((prev) => ({ ...prev, [key]: value }));

  const addFile = (file: File) => setFiles((prev) => [...prev, { file, documentType: DOCUMENT_TYPE_OPTIONS[0] }]);
  const removeFile = (idx: number) => setFiles((prev) => prev.filter((_, i) => i !== idx));
  const updateFileType = (idx: number, documentType: string) =>
    setFiles((prev) => prev.map((f, i) => (i === idx ? { ...f, documentType } : f)));

  const handleSubmit = async () => {
    if (!identity.title || !identity.exportCountry || !identity.importCountry || !identity.itemName) {
      alert('제목, 수출국, 수입국, 품목은 필수입니다.');
      return;
    }
    if (files.length === 0) {
      alert('업로드할 서류를 1개 이상 추가해주세요.');
      return;
    }
    setSubmitting(true);
    try {
      const payload: WorkflowSessionCreateData = { ...identity };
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
      <div style={{ marginBottom: 16 }}>
        <span onClick={() => navigate('/create')} style={backLink}>← 시작 방식 다시 선택</span>
      </div>
      <h2 style={{ marginBottom: 16 }}>서류 업로드해서 생성/검토하기</h2>

      <section style={card}>
        <h3 style={sectionTitle}>기본 식별 정보</h3>
        <p style={{ fontSize: 12, color: '#888', marginBottom: 12 }}>
          업로드한 서류를 처리할 수출 건을 구분하기 위한 최소 정보입니다. 자세한 항목은 다음 단계에서 보완할 수 있습니다.
        </p>
        <div style={grid2}>
          <Field label="제목 *"><input style={input} value={identity.title} onChange={(e) => updateIdentity('title', e.target.value)} /></Field>
          <Field label="품목 *"><input style={input} value={identity.itemName} onChange={(e) => updateIdentity('itemName', e.target.value)} /></Field>
          <Field label="수출국 *"><input style={input} value={identity.exportCountry} onChange={(e) => updateIdentity('exportCountry', e.target.value)} /></Field>
          <Field label="수입국 *"><input style={input} value={identity.importCountry} onChange={(e) => updateIdentity('importCountry', e.target.value)} /></Field>
        </div>
      </section>

      <section style={card}>
        <h3 style={sectionTitle}>서류 업로드</h3>
        <FileDropzone onFileSelected={addFile} />
        {files.length > 0 && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginTop: 14 }}>
            {files.map((f, idx) => (
              <div key={idx} style={fileRow}>
                <span style={{ fontSize: 16 }}>📄</span>
                <span style={fileName} title={f.file.name}>{f.file.name}</span>
                <select value={f.documentType} onChange={(e) => updateFileType(idx, e.target.value)} style={fileTypeSelect}>
                  {DOCUMENT_TYPE_OPTIONS.map((t) => <option key={t} value={t}>{t}</option>)}
                </select>
                <button onClick={() => removeFile(idx)} style={removeBtn} aria-label="파일 삭제" title="삭제">✕</button>
              </div>
            ))}
          </div>
        )}
      </section>

      <button onClick={handleSubmit} disabled={submitting} style={primaryBtn}>
        {submitting ? '처리 중...' : '업로드하고 시작하기 →'}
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

const backLink: React.CSSProperties = { fontSize: 13, color: '#1a237e', textDecoration: 'underline', cursor: 'pointer' };
const card: React.CSSProperties = { background: 'white', borderRadius: 8, padding: 20, marginBottom: 20, boxShadow: '0 1px 3px rgba(0,0,0,0.08)' };
const sectionTitle: React.CSSProperties = { fontSize: 15, marginBottom: 14 };
const grid2: React.CSSProperties = { display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 };
const input: React.CSSProperties = { width: '100%', padding: '8px 10px', border: '1px solid #ccc', borderRadius: 4, fontSize: 13 };
const primaryBtn: React.CSSProperties = { padding: '12px 24px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 14, fontWeight: 600 };

const fileRow: React.CSSProperties = {
  display: 'flex', alignItems: 'center', gap: 10,
  padding: '8px 12px', background: '#f5f5f7', borderRadius: 6, border: '1px solid #eee',
};
const fileName: React.CSSProperties = {
  flex: 1, fontSize: 13, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', minWidth: 0,
};
const fileTypeSelect: React.CSSProperties = { fontSize: 12, padding: '3px 6px', borderRadius: 4, border: '1px solid #ccc' };
const removeBtn: React.CSSProperties = {
  fontSize: 13, color: '#c62828', background: 'none', border: 'none', cursor: 'pointer',
  width: 22, height: 22, display: 'flex', alignItems: 'center', justifyContent: 'center', borderRadius: '50%',
};
