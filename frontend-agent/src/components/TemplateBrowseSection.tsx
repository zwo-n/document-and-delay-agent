import React, { useMemo, useState } from 'react';
import { DOCUMENT_TEMPLATES, type DocumentTemplate } from '../data/templates';
import TemplateCard from './TemplateCard';
import TemplatePreviewModal from './TemplatePreviewModal';

/**
 * "전체 서류 양식 둘러보기" 섹션. 랜딩 화면 상단의 SearchBar(RAG 질의)와는 완전히 분리되어 있다.
 * - RAG API는 절대 호출하지 않는다.
 * - templates/*.json을 정적으로 임포트한 DOCUMENT_TEMPLATES 9개를 항상 카드 그리드로 보여준다.
 * - 필터 입력은 document_type 문자열에 대한 로컬(클라이언트) 매칭만 수행한다.
 * - 필터가 비어 있으면 9개 전체를 보여준다 (검색어 없이도 항상 둘러볼 수 있어야 하므로).
 */
export default function TemplateBrowseSection() {
  const [filter, setFilter] = useState('');
  const [previewTemplate, setPreviewTemplate] = useState<DocumentTemplate | null>(null);

  const filtered = useMemo(() => {
    const q = filter.trim().toLowerCase();
    if (!q) return DOCUMENT_TEMPLATES;
    return DOCUMENT_TEMPLATES.filter((t) => t.document_type.toLowerCase().includes(q));
  }, [filter]);

  return (
    <section style={{ marginTop: 56 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
        <h3 style={{ fontSize: 16, margin: 0 }}>전체 서류 양식 둘러보기</h3>
      </div>
      <p style={{ color: '#888', fontSize: 12, marginTop: 0, marginBottom: 16 }}>
        위 검색창(자연어 질문)과는 별개로, 어떤 서류 양식이 있는지 이름으로만 훑어보는 목록입니다.
      </p>

      <input
        style={filterInput}
        placeholder="문서명으로 필터링 (예: 선하증권, 포장)"
        value={filter}
        onChange={(e) => setFilter(e.target.value)}
      />

      {filtered.length === 0 ? (
        <div style={{ textAlign: 'center', padding: 32, color: '#888', background: 'white', borderRadius: 8, border: '1px dashed #ddd' }}>
          <p style={{ margin: 0, fontSize: 14 }}>"{filter}"와 일치하는 서류 양식이 없습니다.</p>
        </div>
      ) : (
        <div style={grid}>
          {filtered.map((t) => (
            <TemplateCard key={t.key} template={t} onPreview={() => setPreviewTemplate(t)} />
          ))}
        </div>
      )}

      {previewTemplate && (
        <TemplatePreviewModal template={previewTemplate} onClose={() => setPreviewTemplate(null)} />
      )}
    </section>
  );
}

const filterInput: React.CSSProperties = {
  width: '100%', padding: '10px 14px', fontSize: 13, border: '1px solid #ddd', borderRadius: 6, marginBottom: 20,
  boxSizing: 'border-box',
};

const grid: React.CSSProperties = {
  display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(220px, 1fr))', gap: 14,
};
