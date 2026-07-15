import React, { useRef, useState } from 'react';

interface FileDropzoneProps {
  onFileSelected: (file: File) => void;
}

/**
 * 기본 브라우저 <input type="file"> 스타일(회색 "파일 선택" 버튼)을 감추고,
 * 점선 테두리 드롭존 박스로 대체하는 컴포넌트. 실제 파일 선택 동작은 숨겨진
 * input이 그대로 담당하므로, 클릭 시 input.click()을 트리거하고 드래그&드롭도
 * 같은 input change 핸들러로 연결한다.
 */
export default function FileDropzone({ onFileSelected }: FileDropzoneProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [isDragOver, setIsDragOver] = useState(false);

  const handleClick = () => inputRef.current?.click();

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) onFileSelected(file);
    // 같은 파일을 다시 선택해도 change 이벤트가 발생하도록 값을 비워준다.
    e.target.value = '';
  };

  const handleDrop = (e: React.DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setIsDragOver(false);
    const file = e.dataTransfer.files?.[0];
    if (file) onFileSelected(file);
  };

  return (
    <div
      onClick={handleClick}
      onDragOver={(e) => { e.preventDefault(); setIsDragOver(true); }}
      onDragLeave={() => setIsDragOver(false)}
      onDrop={handleDrop}
      style={{ ...dropzone, ...(isDragOver ? dropzoneActive : {}) }}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') handleClick(); }}
    >
      <input ref={inputRef} type="file" onChange={handleInputChange} style={{ display: 'none' }} />
      <span style={{ fontSize: 28 }}>📁</span>
      <span style={{ fontSize: 13, color: '#555', fontWeight: 600 }}>파일을 드래그하거나 클릭해서 업로드하세요</span>
      <span style={{ fontSize: 11, color: '#999' }}>PDF, 이미지 등 서류 파일 1개씩 추가됩니다</span>
    </div>
  );
}

const dropzone: React.CSSProperties = {
  display: 'flex',
  flexDirection: 'column',
  alignItems: 'center',
  justifyContent: 'center',
  gap: 6,
  padding: '28px 16px',
  border: '2px dashed #cfd3dc',
  borderRadius: 8,
  background: '#fafafa',
  cursor: 'pointer',
  textAlign: 'center',
  transition: 'background 0.15s ease, border-color 0.15s ease',
};

const dropzoneActive: React.CSSProperties = {
  background: '#eef0fb',
  borderColor: '#1a237e',
};
