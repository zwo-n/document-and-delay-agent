import React, { useState, useEffect, useRef } from 'react';
import { uploadDocument, getUploadedDocuments } from '../api/client';
import type { UploadedDocument } from '../types';

export default function DocumentUpload({ caseId }: { caseId: number }) {
  const [docs, setDocs] = useState<UploadedDocument[]>([]);
  const [uploading, setUploading] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);

  useEffect(() => { loadDocs(); }, [caseId]);
  const loadDocs = async () => { try { const res = await getUploadedDocuments(caseId); setDocs(res.data); } catch {} };

  const handleUpload = async () => {
    const file = fileRef.current?.files?.[0];
    if (!file) return;
    setUploading(true);
    try { await uploadDocument(caseId, file); loadDocs(); if (fileRef.current) fileRef.current.value = ''; }
    catch { alert('업로드 실패'); }
    finally { setUploading(false); }
  };

  return (
    <div>
      <h3>서류 업로드 / OCR</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>기존 서류 파일을 업로드하면 OCR로 텍스트를 추출합니다. (현재 Mock OCR)</p>

      <div style={{ display: 'flex', gap: 12, alignItems: 'center', marginBottom: 20 }}>
        <input type="file" ref={fileRef} accept=".pdf,.png,.jpg,.jpeg,.doc,.docx" />
        <button onClick={handleUpload} disabled={uploading} style={btn}>{uploading ? '업로드 중...' : '업로드'}</button>
      </div>

      {docs.map(doc => (
        <div key={doc.id} style={{ border: '1px solid #e0e0e0', borderRadius: 8, padding: 16, marginBottom: 12 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <strong>{doc.file_name}</strong>
            <span style={{ fontSize: 12, color: '#888' }}>{doc.uploaded_at.split('T')[0]}</span>
          </div>
          {doc.ocr_text && (
            <details style={{ marginTop: 8 }}>
              <summary style={{ cursor: 'pointer', fontSize: 13, color: '#1a237e' }}>OCR 결과 보기</summary>
              <pre style={{ fontSize: 11, background: '#f5f5f5', padding: 12, borderRadius: 4, marginTop: 8, maxHeight: 200, overflow: 'auto' }}>{doc.ocr_text}</pre>
            </details>
          )}
        </div>
      ))}
    </div>
  );
}

const btn: React.CSSProperties = { padding: '8px 16px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 13 };
