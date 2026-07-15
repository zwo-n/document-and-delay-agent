import React, { useState } from 'react';

interface SearchBarProps {
  onSearch: (query: string) => void;
}

/**
 * 랜딩 화면 최상단에 카드 없이 배경 위에 바로 떠 있는 검색창.
 * 이전에는 흰 박스 카드(아이콘/제목/설명 포함) 안에 검색창이 들어있었지만,
 * 이제는 카드를 없애고 input + 버튼만 남긴다.
 */
export default function SearchBar({ onSearch }: SearchBarProps) {
  const [query, setQuery] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const q = query.trim();
    if (!q) return;
    onSearch(q);
  };

  return (
    <form onSubmit={handleSubmit} style={form}>
      <span style={{ fontSize: 16, color: '#888' }}>🔍</span>
      <input
        style={input}
        placeholder="예: 화장품 수출 시 필요한 서류가 뭐야?"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
      />
      <button type="submit" style={btn}>검색</button>
    </form>
  );
}

const form: React.CSSProperties = {
  width: '100%',
  display: 'flex',
  alignItems: 'center',
  gap: 8,
  padding: '14px 22px',
  border: '1px solid #ddd',
  borderRadius: 28,
  background: 'white',
  boxShadow: '0 1px 4px rgba(0,0,0,0.08)',
};

const input: React.CSSProperties = {
  flex: 1,
  border: 'none',
  outline: 'none',
  fontSize: 14,
  background: 'transparent',
  minWidth: 0,
};

const btn: React.CSSProperties = {
  padding: '9px 20px',
  background: '#1a237e',
  color: 'white',
  border: 'none',
  borderRadius: 18,
  cursor: 'pointer',
  fontSize: 13,
  fontWeight: 600,
  whiteSpace: 'nowrap',
};
