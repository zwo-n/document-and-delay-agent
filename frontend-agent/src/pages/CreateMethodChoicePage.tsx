import React from 'react';
import { useNavigate } from 'react-router-dom';
import ActionCard from '../components/ActionCard';

/**
 * "문서 생성 및 검토하러 가기"를 누른 다음 보여주는 분기 화면.
 * 바로 생성 화면으로 가지 않고, 입력/업로드 중 하나를 먼저 고르게 한다.
 */
export default function CreateMethodChoicePage() {
  const navigate = useNavigate();

  return (
    <div style={{ maxWidth: 800, margin: '0 auto', padding: '48px 24px' }}>
      <div style={{ marginBottom: 32 }}>
        <span onClick={() => navigate('/')} style={backLink}>← 처음으로</span>
      </div>

      <div style={{ textAlign: 'center', marginBottom: 40 }}>
        <h2 style={{ fontSize: 22, marginBottom: 8 }}>어떤 방식으로 시작할까요?</h2>
        <p style={{ color: '#666', fontSize: 14 }}>기본정보를 직접 입력하거나, 가지고 있는 서류 파일을 업로드해서 시작할 수 있습니다.</p>
      </div>

      <div style={{ display: 'flex', gap: 24, flexWrap: 'wrap', justifyContent: 'center' }}>
        <ActionCard
          icon="⌨️"
          title="입력하기"
          description="기본정보를 직접 입력해서 서류를 생성합니다"
          onClick={() => navigate('/create/input')}
        />
        <ActionCard
          icon="📤"
          title="업로드하기"
          description="가지고 있는 서류 파일을 업로드해서 검토/생성합니다"
          onClick={() => navigate('/create/upload')}
        />
      </div>
    </div>
  );
}

const backLink: React.CSSProperties = { fontSize: 13, color: '#1a237e', textDecoration: 'underline', cursor: 'pointer' };
