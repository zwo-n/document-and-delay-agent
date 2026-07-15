import React from 'react';
import type { DocumentTemplate, DocumentTemplateField } from '../data/templates';

interface TemplatePreviewModalProps {
  template: DocumentTemplate;
  onClose: () => void;
}

/** 템플릿 카드의 "미리보기" 클릭 시 뜨는 모달. 필드 구조를 표로 보여준다. */
export default function TemplatePreviewModal({ template, onClose }: TemplatePreviewModalProps) {
  return (
    <div style={overlay} onClick={onClose}>
      <div style={modal} onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
          <h3 style={{ fontSize: 17, margin: 0 }}>{template.document_type}</h3>
          <button onClick={onClose} style={closeBtn}>닫기</button>
        </div>

        <table style={{ width: '100%', borderCollapse: 'collapse' }}>
          <thead>
            <tr style={{ background: '#fafafa', borderBottom: '2px solid #eee' }}>
              <th style={th}>필드명</th>
              <th style={th}>설명</th>
              <th style={th}>타입</th>
              <th style={th}>반복</th>
            </tr>
          </thead>
          <tbody>
            {template.fields.map((f) => <FieldRows key={f.field_key} field={f} depth={0} />)}
          </tbody>
        </table>
      </div>
    </div>
  );
}

/** 배열/객체형 필드는 하위 fields를 들여쓰기해서 같은 표 안에 이어서 보여준다. */
function FieldRows({ field, depth }: { field: DocumentTemplateField; depth: number }) {
  return (
    <>
      <tr style={{ borderBottom: '1px solid #f0f0f0' }}>
        <td style={{ ...td, paddingLeft: 12 + depth * 20 }}>{depth > 0 ? '└ ' : ''}{field.field_name}</td>
        <td style={td}>{field.description}</td>
        <td style={{ ...td, color: '#888' }}>{field.data_type}</td>
        <td style={td}>{field.is_repeated ? '예' : '-'}</td>
      </tr>
      {field.fields?.map((child) => <FieldRows key={child.field_key} field={child} depth={depth + 1} />)}
    </>
  );
}

const overlay: React.CSSProperties = {
  position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.4)',
  display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000,
};

const modal: React.CSSProperties = {
  background: 'white', borderRadius: 8, padding: 24,
  width: '90%', maxWidth: 640, maxHeight: '80vh', overflowY: 'auto',
  boxShadow: '0 4px 20px rgba(0,0,0,0.2)',
};

const closeBtn: React.CSSProperties = {
  padding: '6px 14px', background: '#eee', border: 'none', borderRadius: 4, cursor: 'pointer', fontSize: 13,
};

const th: React.CSSProperties = { padding: '8px 10px', textAlign: 'left', fontSize: 12, color: '#555' };
const td: React.CSSProperties = { padding: '8px 10px', fontSize: 13 };
