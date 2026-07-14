import React, { useState, useEffect } from 'react';
import {
  recommendDocuments, getRequiredDocuments, addRequiredDocument, deleteRequiredDocument,
  getDocuments, updateDocument,
  getUploadedDocuments, runDocumentAgent, runDocumentAgentWithFile,
} from '../api/client';
import type { ProjectDocument, AgentResponse } from '../types';
import AgentLogPanel from '../components/AgentLogPanel';

// 백엔드 DocumentServiceUtil.slug()와 동일한 규칙으로
// "Commercial Invoice" / "commercial_invoice" 등 표기가 달라도 같은 서류로 매칭한다.
function normalizeDocType(type: string): string {
  if (!type) return '';
  return type.trim().toLowerCase()
    .replace(/[^a-z0-9가-힣]+/g, '_')
    .replace(/_+/g, '_')
    .replace(/^_|_$/g, '');
}

export default function DocumentManagement({ caseId }: { caseId: string }) {
  const [requiredDocs, setRequiredDocs] = useState<ProjectDocument[]>([]);
  const [generatedDocs, setGeneratedDocs] = useState<ProjectDocument[]>([]);
  const [uploadedDocs, setUploadedDocs] = useState<ProjectDocument[]>([]);
  const [loadingList, setLoadingList] = useState(true);
  const [recommending, setRecommending] = useState(false);
  const [genLoadingType, setGenLoadingType] = useState<string | null>(null);
  const [uploadingType, setUploadingType] = useState<string | null>(null);
  const [expandedType, setExpandedType] = useState<string | null>(null);
  const [agentLog, setAgentLog] = useState<AgentResponse | null>(null);
  const [editType, setEditType] = useState<string | null>(null);
  const [editContent, setEditContent] = useState('');

  // 직접 추가 폼
  const [showAddForm, setShowAddForm] = useState(false);
  const [newDocType, setNewDocType] = useState('');
  const [newDocReason, setNewDocReason] = useState('');
  const [newDocRequired, setNewDocRequired] = useState(true);

  useEffect(() => { loadAll(); }, [caseId]);

  const loadAll = async () => {
    setLoadingList(true);
    try {
      const [reqRes, genRes, upRes] = await Promise.all([
        getRequiredDocuments(caseId),
        getDocuments(caseId),
        getUploadedDocuments(caseId),
      ]);
      setRequiredDocs(reqRes.data);
      setGeneratedDocs(genRes.data);
      setUploadedDocs(upRes.data);
    } catch { /* 최초 진입 시 목록이 없을 수 있음 */ }
    finally { setLoadingList(false); }
  };

  const handleRecommend = async () => {
    setRecommending(true);
    try {
      const res = await recommendDocuments(caseId);
      setRequiredDocs(res.data);
    } catch (e: any) {
      alert('추천 실패: ' + (e.response?.data?.message || e.response?.data?.detail || ''));
    } finally {
      setRecommending(false);
    }
  };

  const handleAddManual = async () => {
    if (!newDocType.trim()) { alert('서류 이름을 입력해주세요.'); return; }
    try {
      const res = await addRequiredDocument(caseId, {
        document_type: newDocType.trim(),
        required: newDocRequired,
        reason: newDocReason.trim() || undefined,
      });
      setRequiredDocs(prev => [...prev, res.data]);
      setNewDocType(''); setNewDocReason(''); setNewDocRequired(true);
      setShowAddForm(false);
    } catch {
      alert('추가 실패');
    }
  };

  const handleDeleteRequired = async (documentType: string) => {
    if (!confirm('이 서류 항목을 목록에서 삭제할까요?')) return;
    try {
      await deleteRequiredDocument(caseId, documentType);
      setRequiredDocs(prev => prev.filter(d => d.document_type !== documentType));
    } catch {
      alert('삭제 실패');
    }
  };

  // "서류 생성" 버튼 -> Document Agent 호출 (KNOWLEDGE_SEARCH -> GENERATE_DOCUMENT -> STORAGE를
  // Agent가 스스로 선택해서 실행한다). 저장 스키마가 기존 DocumentService와 동일해서
  // 결과는 기존 getDocuments()로 다시 조회하면 그대로 보인다.
  const handleGenerate = async (documentType: string) => {
    setGenLoadingType(documentType);
    try {
      const res = await runDocumentAgent({
        message: `${documentType} 만들어줘`,
        projectId: caseId,
        documentType,
      });
      setAgentLog(res.data);
      const genRes = await getDocuments(caseId);
      setGeneratedDocs(genRes.data);
      setExpandedType(documentType);
    } catch {
      alert('서류 생성 실패');
    } finally {
      setGenLoadingType(null);
    }
  };

  // "서류 업로드" 버튼 -> Document Agent 호출 (파일 첨부 요청, OCR -> STORAGE를 Agent가 선택).
  const handleUploadFor = async (documentType: string, file: File) => {
    setUploadingType(documentType);
    try {
      const res = await runDocumentAgentWithFile(file, {
        message: `이 ${documentType} 파일을 저장해줘`,
        projectId: caseId,
        documentType,
      });
      setAgentLog(res.data);
      const upRes = await getUploadedDocuments(caseId);
      setUploadedDocs(upRes.data);
      setExpandedType(documentType);
    } catch {
      alert('업로드 실패');
    } finally {
      setUploadingType(null);
    }
  };

  const handleSaveEdit = async (documentType: string) => {
    try {
      await updateDocument(caseId, documentType, editContent);
      setEditType(null);
      const res = await getDocuments(caseId);
      setGeneratedDocs(res.data);
    } catch {
      alert('저장 실패');
    }
  };

  const findGenerated = (documentType: string) =>
    generatedDocs.find(d => normalizeDocType(d.document_type) === normalizeDocType(documentType));

  const findUploaded = (documentType: string) =>
    uploadedDocs.filter(d => d.document_type && normalizeDocType(d.document_type) === normalizeDocType(documentType));

  if (loadingList) return <div>로딩 중...</div>;

  return (
    <div>
      <h3>서류 관리</h3>
      <p style={{ color: '#666', fontSize: 13, margin: '8px 0 16px' }}>
        필요한 서류 목록을 추천받고, 각 항목별로 초안을 생성하거나 보유한 서류 파일을 업로드하세요.
        시스템이 놓친 서류가 있다면 직접 추가할 수 있습니다.
      </p>

      <div style={{ display: 'flex', gap: 8, marginBottom: 16 }}>
        <button onClick={handleRecommend} disabled={recommending} style={btn}>
          {recommending ? '분석 중...' : (requiredDocs.length > 0 ? '🔄 서류 추천 다시 실행' : '서류 추천 실행')}
        </button>
        <button onClick={() => setShowAddForm(v => !v)} style={btnOutline}>
          + 서류 직접 추가
        </button>
      </div>

      {showAddForm && (
        <div style={{ border: '1px solid #ddd', borderRadius: 6, padding: 12, marginBottom: 16, background: '#fafafa' }}>
          <div style={{ display: 'flex', gap: 8, marginBottom: 8, flexWrap: 'wrap' }}>
            <input placeholder="서류 이름 (예: 위생증명서)" value={newDocType} onChange={e => setNewDocType(e.target.value)}
              style={{ flex: '1 1 200px', padding: 8, border: '1px solid #ccc', borderRadius: 4, fontSize: 13 }} />
            <input placeholder="사유 (선택)" value={newDocReason} onChange={e => setNewDocReason(e.target.value)}
              style={{ flex: '2 1 260px', padding: 8, border: '1px solid #ccc', borderRadius: 4, fontSize: 13 }} />
            <label style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 13 }}>
              <input type="checkbox" checked={newDocRequired} onChange={e => setNewDocRequired(e.target.checked)} />
              필수 서류
            </label>
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            <button onClick={handleAddManual} style={{ ...btn, fontSize: 12, padding: '6px 14px' }}>추가</button>
            <button onClick={() => setShowAddForm(false)} style={{ ...btnOutline, fontSize: 12, padding: '6px 14px' }}>취소</button>
          </div>
        </div>
      )}

      {requiredDocs.length === 0 ? (
        <p style={{ color: '#999', fontSize: 13 }}>아직 서류 목록이 없습니다. "서류 추천 실행" 또는 "서류 직접 추가"로 시작하세요.</p>
      ) : (
        <table style={{ width: '100%', borderCollapse: 'collapse' }}>
          <thead>
            <tr style={{ background: '#f5f5f5', borderBottom: '2px solid #ddd' }}>
              <th style={th}>서류 유형</th>
              <th style={th}>필수</th>
              <th style={th}>사유</th>
              <th style={th}>상태</th>
              <th style={th}>작업</th>
            </tr>
          </thead>
          <tbody>
            {requiredDocs.map(rd => {
              const gen = findGenerated(rd.document_type);
              const ups = findUploaded(rd.document_type);
              const isExpanded = expandedType === rd.document_type;
              return (
                <React.Fragment key={rd.document_type}>
                  <tr style={{ borderBottom: '1px solid #eee' }}>
                    <td style={td}>
                      <strong>{rd.document_type}</strong>
                      {rd.source === 'MANUAL' && (
                        <span style={{ marginLeft: 6, fontSize: 11, color: '#ff6f00', border: '1px solid #ff6f00', borderRadius: 3, padding: '1px 5px' }}>직접 추가</span>
                      )}
                    </td>
                    <td style={td}>{rd.required ? '✅ 필수' : '선택'}</td>
                    <td style={{ ...td, color: '#666', fontSize: 12 }}>{rd.reason}</td>
                    <td style={td}>
                      {gen && <span style={statusBadge('#1a237e')}>생성됨 v{gen.version}</span>}
                      {ups.length > 0 && <span style={{ ...statusBadge('#2e7d32'), marginLeft: 4 }}>업로드 {ups.length}건</span>}
                      {!gen && ups.length === 0 && <span style={{ color: '#bbb', fontSize: 12 }}>대기</span>}
                    </td>
                    <td style={td}>
                      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                        <button onClick={() => handleGenerate(rd.document_type)} disabled={genLoadingType === rd.document_type}
                          style={smallBtn}>
                          {genLoadingType === rd.document_type ? '생성 중...' : '서류 생성'}
                        </button>
                        <label style={{ ...smallBtn, display: 'inline-block' }}>
                          {uploadingType === rd.document_type ? '업로드 중...' : '서류 업로드'}
                          <input type="file" style={{ display: 'none' }}
                            disabled={uploadingType === rd.document_type}
                            onChange={e => { const f = e.target.files?.[0]; if (f) handleUploadFor(rd.document_type, f); e.target.value = ''; }} />
                        </label>
                        {(gen || ups.length > 0) && (
                          <button onClick={() => setExpandedType(isExpanded ? null : rd.document_type)} style={smallBtnOutline}>
                            {isExpanded ? '접기' : '내용 보기'}
                          </button>
                        )}
                        {rd.source === 'MANUAL' && (
                          <button onClick={() => handleDeleteRequired(rd.document_type)} style={{ ...smallBtnOutline, color: '#c62828', borderColor: '#c62828' }}>
                            삭제
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                  {isExpanded && (
                    <tr>
                      <td colSpan={5} style={{ padding: '0 12px 16px', background: '#fafafa' }}>
                        {gen && (
                          <div style={{ marginTop: 12 }}>
                            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                              <strong style={{ fontSize: 13 }}>생성된 서류 (v{gen.version})</strong>
                              {editType !== gen.document_type && (
                                <button onClick={() => { setEditType(gen.document_type); setEditContent(gen.content || ''); }} style={smallBtnOutline}>✏️ 편집</button>
                              )}
                            </div>
                            {editType === gen.document_type ? (
                              <>
                                <textarea value={editContent} onChange={e => setEditContent(e.target.value)} rows={12}
                                  style={{ width: '100%', fontFamily: 'monospace', fontSize: 12, padding: 8, border: '1px solid #ddd', borderRadius: 4, marginTop: 6 }} />
                                <div style={{ marginTop: 8, display: 'flex', gap: 8 }}>
                                  <button onClick={() => handleSaveEdit(gen.document_type)} style={{ ...btn, fontSize: 12, padding: '6px 14px' }}>저장</button>
                                  <button onClick={() => setEditType(null)} style={{ ...btnOutline, fontSize: 12, padding: '6px 14px' }}>취소</button>
                                </div>
                              </>
                            ) : (
                              <pre style={{ fontSize: 12, background: 'white', padding: 12, borderRadius: 4, overflow: 'auto', maxHeight: 260, marginTop: 6, border: '1px solid #eee' }}>{gen.content}</pre>
                            )}
                          </div>
                        )}
                        {ups.length > 0 && (
                          <div style={{ marginTop: 12 }}>
                            <strong style={{ fontSize: 13 }}>업로드된 파일</strong>
                            {ups.map(u => (
                              <div key={u.document_type} style={{ border: '1px solid #e0e0e0', borderRadius: 6, padding: 10, marginTop: 6, background: 'white' }}>
                                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13 }}>
                                  <span>{u.file_name}</span>
                                  <span style={{ color: '#888', fontSize: 12 }}>{u.uploaded_at?.split('T')[0]}</span>
                                </div>
                                {u.ocr_text && (
                                  <details style={{ marginTop: 6 }}>
                                    <summary style={{ cursor: 'pointer', fontSize: 12, color: '#1a237e' }}>OCR 결과 보기</summary>
                                    <pre style={{ fontSize: 11, background: '#f5f5f5', padding: 10, borderRadius: 4, marginTop: 6, maxHeight: 180, overflow: 'auto' }}>{u.ocr_text}</pre>
                                  </details>
                                )}
                              </div>
                            ))}
                          </div>
                        )}
                      </td>
                    </tr>
                  )}
                </React.Fragment>
              );
            })}
          </tbody>
        </table>
      )}

      <AgentLogPanel response={agentLog} />
    </div>
  );
}

const btn: React.CSSProperties = { padding: '10px 20px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 13 };
const btnOutline: React.CSSProperties = { padding: '10px 20px', background: 'white', color: '#1a237e', border: '1px solid #1a237e', borderRadius: 4, cursor: 'pointer', fontSize: 13 };
const smallBtn: React.CSSProperties = { padding: '6px 10px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 12 };
const smallBtnOutline: React.CSSProperties = { padding: '6px 10px', background: 'white', color: '#1a237e', border: '1px solid #1a237e', borderRadius: 4, cursor: 'pointer', fontSize: 12 };
const th: React.CSSProperties = { padding: '10px 12px', textAlign: 'left', fontSize: 13 };
const td: React.CSSProperties = { padding: '10px 12px', fontSize: 13, verticalAlign: 'top' };
const statusBadge = (color: string): React.CSSProperties => ({ fontSize: 11, color, border: `1px solid ${color}`, borderRadius: 3, padding: '2px 6px' });
