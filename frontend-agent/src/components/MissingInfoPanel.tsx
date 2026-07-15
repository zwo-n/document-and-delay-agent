import React, { useRef, useState } from 'react';
import type { MissingFieldGroup } from '../utils/issueGrouping';
import { uploadDocument } from '../api/client';

/**
 * 검토 이슈 대부분이 "누락"인 상황을 위한 일괄 입력 패널.
 * 개념(예: "원산지")별로 입력창 하나를 두고, 값을 확정하면 그 개념에 해당하는 모든
 * (문서, 필드) 쌍에 동일한 값을 한 번에 "수정 예정"으로 등록한다. 실제 반영은
 * 페이지 하단 "재검토 실행"을 눌렀을 때 기존 흐름대로 한 번에 일어난다.
 *
 * 값을 직접 타이핑하는 대신, 그 정보가 담긴 서류(스캔본/사진)를 업로드할 수도 있다.
 * 그룹은 여러 문서에 걸쳐있을 수 있어(예: "원산지"가 4개 서류에서 누락), 업로드는
 * 그 중 대표 문서 하나를 골라 원본을 교체하는 방식으로 동작한다 - 재검토를 실행하면
 * Document Agent가 그 파일을 OCR로 읽어 값을 다시 채운다.
 */
export default function MissingInfoPanel({
  groups,
  appliedKeys,
  onApply,
  onUnapply,
  sessionId,
}: {
  groups: MissingFieldGroup[];
  /** 이미 값을 입력해 적용한 그룹의 key 집합 (버튼/입력창 상태 표시용) */
  appliedKeys: Set<string>;
  onApply: (group: MissingFieldGroup, value: string) => void;
  onUnapply: (group: MissingFieldGroup) => void;
  /** 서류 업로드 버튼용. 없으면 업로드 옵션을 표시하지 않는다. */
  sessionId?: string;
}) {
  const [values, setValues] = useState<Record<string, string>>({});
  const [expanded, setExpanded] = useState(true);
  const [uploadTargetDoc, setUploadTargetDoc] = useState<Record<string, string>>({});
  const [uploadingKey, setUploadingKey] = useState<string | null>(null);
  const [uploadedFileByGroup, setUploadedFileByGroup] = useState<Record<string, string>>({});
  const fileInputRefs = useRef<Record<string, HTMLInputElement | null>>({});

  if (groups.length === 0) return null;

  const appliedCount = groups.filter((g) => appliedKeys.has(g.key)).length;

  const handleFileSelected = async (group: MissingFieldGroup, file: File) => {
    if (!sessionId) return;
    const targetDoc = uploadTargetDoc[group.key] || group.instances[0].documentType;
    setUploadingKey(group.key);
    try {
      await uploadDocument(sessionId, file, targetDoc);
      setUploadedFileByGroup((prev) => ({ ...prev, [group.key]: `${file.name} (${targetDoc})` }));
    } catch (err) {
      console.error(err);
      alert('파일 업로드에 실패했습니다.');
    } finally {
      setUploadingKey(null);
    }
  };

  return (
    <section style={{ background: '#fffde7', border: '1px solid #fbc02d', borderRadius: 8, padding: 20, marginBottom: 16 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', cursor: 'pointer' }} onClick={() => setExpanded(!expanded)}>
        <h3 style={{ fontSize: 15, margin: 0 }}>
          {expanded ? '▼' : '▶'} 부족한 정보 입력 ({appliedCount}/{groups.length}건 완료)
        </h3>
      </div>
      {expanded && (
        <>
          <p style={{ fontSize: 12.5, color: '#795548', margin: '8px 0 16px' }}>
            검토 결과 대부분이 "값이 비어있어서" 발생한 이슈입니다. 아래에 값을 입력하면 관련된 모든 서류의 해당 항목에
            한 번에 채워집니다. 입력 후 페이지 하단의 "재검토 실행"을 눌러야 실제로 반영됩니다.
          </p>
          <div style={{ display: 'grid', gap: 10 }}>
            {groups.map((group) => {
              const applied = appliedKeys.has(group.key);
              const value = values[group.key] ?? '';
              const uploadedFile = uploadedFileByGroup[group.key];
              const uploading = uploadingKey === group.key;
              const multipleTargets = group.instances.length > 1;
              return (
                <div key={group.key}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    <label style={{ fontSize: 13, width: 160, flexShrink: 0, fontWeight: 600 }}>
                      {group.label}
                      <span style={{ color: '#999', fontWeight: 400, marginLeft: 4 }}>({group.instances.length}건)</span>
                    </label>
                    <input
                      value={value}
                      disabled={applied}
                      placeholder={group.sampleSuggestion || `${group.label} 입력`}
                      onChange={(e) => setValues((prev) => ({ ...prev, [group.key]: e.target.value }))}
                      style={{ flex: 1, padding: '7px 10px', border: '1px solid #ccc', borderRadius: 4, fontSize: 13, background: applied ? '#f5f5f5' : 'white' }}
                    />
                    {!applied ? (
                      <button
                        onClick={() => { if (value.trim()) onApply(group, value.trim()); }}
                        disabled={!value.trim()}
                        style={applyBtn}
                      >
                        적용
                      </button>
                    ) : (
                      <button onClick={() => onUnapply(group)} style={undoBtn}>취소</button>
                    )}
                    {sessionId && !applied && (
                      <>
                        <button onClick={() => fileInputRefs.current[group.key]?.click()} disabled={uploading} style={uploadBtn}>
                          {uploading ? '업로드 중...' : '📎 서류 업로드'}
                        </button>
                        <input
                          ref={(el) => { fileInputRefs.current[group.key] = el; }}
                          type="file"
                          accept="application/pdf,image/*"
                          style={{ display: 'none' }}
                          onChange={(e) => {
                            const file = e.target.files?.[0];
                            e.target.value = '';
                            if (file) handleFileSelected(group, file);
                          }}
                        />
                      </>
                    )}
                  </div>
                  {sessionId && multipleTargets && !applied && (
                    <div style={{ marginLeft: 168, marginTop: 4, fontSize: 11, color: '#888' }}>
                      업로드할 서류:
                      <select
                        value={uploadTargetDoc[group.key] || group.instances[0].documentType}
                        onChange={(e) => setUploadTargetDoc((prev) => ({ ...prev, [group.key]: e.target.value }))}
                        style={{ fontSize: 11, marginLeft: 6, padding: '2px 4px' }}
                      >
                        {group.instances.map((inst) => (
                          <option key={inst.documentType} value={inst.documentType}>{inst.documentType}</option>
                        ))}
                      </select>
                    </div>
                  )}
                  {uploadedFile && (
                    <div style={{ marginLeft: 168, marginTop: 4, fontSize: 12, color: '#1565c0', fontWeight: 600 }}>
                      📎 업로드됨: {uploadedFile} (재검토 실행 시 이 서류에서 내용을 다시 인식합니다)
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </>
      )}
    </section>
  );
}

const applyBtn: React.CSSProperties = { padding: '7px 14px', fontSize: 12, background: '#1a237e', color: 'white', border: 'none', borderRadius: 4, cursor: 'pointer', flexShrink: 0 };
const undoBtn: React.CSSProperties = { padding: '7px 14px', fontSize: 12, background: '#e0e0e0', color: '#333', border: 'none', borderRadius: 4, cursor: 'pointer', flexShrink: 0 };
const uploadBtn: React.CSSProperties = { padding: '7px 14px', fontSize: 12, background: 'white', color: '#1a237e', border: '1px solid #1a237e', borderRadius: 4, cursor: 'pointer', flexShrink: 0, whiteSpace: 'nowrap' };
