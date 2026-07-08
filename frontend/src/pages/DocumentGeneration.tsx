import React, { useState, useEffect } from 'react';
import { generateDocuments, getDocuments, updateDocument } from '../api/client';
import type { GeneratedDocument } from '../types';

export default function DocumentGeneration({ caseId }: { caseId: number }) {
  const [docs, setDocs] = useState<GeneratedDocument[]>([]);
  const [loading, setLoading] = useState(false);
  const [editId, setEditId] = useState<number | null>(null);
  const [editContent, setEditContent] = useState('');

  useEffect(() => { loadDocs(); }, [caseId]);

  const loadDocs = async () => {
    try { const res = await getDocuments(caseId); setDocs(res.data); } catch {}
  };

  const handleGenerate = async () => {
    setLoading(true);
    try { const res = await generateDocuments(caseId); setDocs(res.data); }
    catch (e: any) { alert('생성 실패'); }
    finally { setLoading(false); }
  };

  const handleSave = async (docId: number) => {
    try { await updateDocument(caseId, docId, editContent); setEditId(null); loadDocs(); }
    catch { alert('저장 실패'); }
  };

  return (
    <div>
      <h3>서류 자동 생성</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>입력 정보를 기반으로 Commercial Invoice와 Packing List 초안을 생성합니다.</p>
      <button onClick={handleGenerate} disabled={loading} style={btn}>{loading ? '생성 중...' : '서류 생성 실행'}</button>

      {docs.map(doc => (
        <div key={doc.id} style={{ marginTop: 20, border: '1px solid #e0e0e0', borderRadius: 8, overflow: 'hidden' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '10px 16px', background: '#f5f5f5' }}>
            <strong>{doc.document_type === 'commercial_invoice' ? 'Commercial Invoice' : doc.document_type === 'packing_list' ? 'Packing List' : doc.document_type}</strong>
            <span style={{ fontSize: 12, color: '#888' }}>v{doc.version}</span>
          </div>
          <div style={{ padding: 16 }}>
            {editId === doc.id ? (
              <>
                <textarea value={editContent} onChange={e => setEditContent(e.target.value)} rows={15} style={{ width: '100%', fontFamily: 'monospace', fontSize: 12, padding: 8, border: '1px solid #ddd', borderRadius: 4 }} />
                <div style={{ marginTop: 8, display: 'flex', gap: 8 }}>
                  <button onClick={() => handleSave(doc.id)} style={{ ...btn, fontSize: 12, padding: '6px 14px' }}>저장</button>
                  <button onClick={() => setEditId(null)} style={{ padding: '6px 14px', background: '#eee', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 12 }}>취소</button>
                </div>
              </>
            ) : (
              <>
                <pre style={{ fontSize: 12, background: '#fafafa', padding: 12, borderRadius: 4, overflow: 'auto', maxHeight: 300 }}>{doc.content}</pre>
                <button onClick={() => { setEditId(doc.id); setEditContent(doc.content); }} style={{ marginTop: 8, padding: '6px 14px', background: '#ff6f00', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 12 }}>✏️ 편집</button>
              </>
            )}
          </div>
        </div>
      ))}
    </div>
  );
}

const btn: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer' };
