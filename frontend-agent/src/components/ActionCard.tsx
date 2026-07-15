import React from 'react';

interface ActionCardProps {
  icon: string;
  title: string;
  description: string;
  onClick: () => void;
}

/**
 * 랜딩(LandingPage)의 큰 버튼 2개, 생성 방식 분기(CreateMethodChoicePage)의 카드 2개에서
 * 공용으로 쓰는 큰 카드형 버튼. 클릭 가능한 영역 전체가 버튼 역할을 하도록 <button>으로 구현한다.
 */
export default function ActionCard({ icon, title, description, onClick }: ActionCardProps) {
  return (
    <button onClick={onClick} style={card} type="button">
      <span style={iconStyle}>{icon}</span>
      <span style={titleStyle}>{title}</span>
      <span style={descStyle}>{description}</span>
    </button>
  );
}

const card: React.CSSProperties = {
  flex: 1,
  width: '100%',
  minWidth: 260,
  boxSizing: 'border-box',
  padding: '40px 28px',
  background: 'white',
  border: '1px solid #e0e0e0',
  borderRadius: 12,
  boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
  cursor: 'pointer',
  display: 'flex',
  flexDirection: 'column',
  alignItems: 'center',
  textAlign: 'center',
  gap: 10,
  fontFamily: 'inherit',
};

const iconStyle: React.CSSProperties = { fontSize: 40 };
const titleStyle: React.CSSProperties = { fontSize: 18, fontWeight: 700, color: '#1a237e' };
const descStyle: React.CSSProperties = { fontSize: 13, color: '#666' };
