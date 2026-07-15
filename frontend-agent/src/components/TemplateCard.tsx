import React from 'react';
import type { DocumentTemplate } from '../data/templates';

interface TemplateCardProps {
  template: DocumentTemplate;
  onPreview: () => void;
}

/** "전체 서류 양식 둘러보기" 섹션의 카드 하나. RAG 검색과는 무관한 정적 템플릿 데이터를 보여준다. */
export default function TemplateCard({ template, onPreview }: TemplateCardProps) {
  return (
    <div style={card}>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 8, flex: 1 }}>
        <span style={{ fontSize: 28 }}>📄</span>
        <strong style={{ fontSize: 14 }}>{template.document_type}</strong>
        <span style={badge}>{template.fields.length}개 항목</span>
      </div>
      <button onClick={onPreview} style={previewBtn}>미리보기</button>
    </div>
  );
}

const card: React.CSSProperties = {
  background: 'white',
  borderRadius: 8,
  padding: 18,
  boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
  display: 'flex',
  flexDirection: 'column',
  justifyContent: 'space-between',
  gap: 14,
  minHeight: 150,
};

const badge: React.CSSProperties = {
  alignSelf: 'flex-start',
  fontSize: 12,
  color: '#1a237e',
  background: '#e8eaf6',
  padding: '3px 10px',
  borderRadius: 12,
};

const previewBtn: React.CSSProperties = {
  padding: '8px 14px',
  background: '#1a237e',
  color: 'white',
  border: 'none',
  borderRadius: 4,
  cursor: 'pointer',
  fontSize: 13,
  alignSelf: 'flex-start',
};
