import React from 'react';

/**
 * "최종 보고서 생성" 로딩 화면용 순수 CSS 애니메이션.
 * 문서 아이콘이 은은하게 맥동하는 동안, 그 아래 인디고 색 바가 좌→우로 흐르며
 * "작성 중"이라는 인상을 준다. TransportLoadingAnimation과 동일하게 지도/좌표 없이
 * 순수 CSS keyframes만으로 구현했다.
 */
export default function ReportLoadingAnimation() {
  return (
    <div style={wrap}>
      <style>{`
        @keyframes report-icon-pulse {
          0%, 100% { transform: scale(1); opacity: 1; }
          50% { transform: scale(1.08); opacity: 0.7; }
        }
        @keyframes report-bar-slide {
          0% { left: -40%; }
          100% { left: 100%; }
        }
        .report-icon {
          animation: report-icon-pulse 1.6s ease-in-out infinite;
        }
        .report-bar-fill {
          animation: report-bar-slide 1.3s ease-in-out infinite;
        }
      `}</style>
      <span className="report-icon" style={iconStyle}>📄</span>
      <div style={barTrack}>
        <div className="report-bar-fill" style={barFill} />
      </div>
    </div>
  );
}

const wrap: React.CSSProperties = {
  display: 'flex',
  flexDirection: 'column',
  alignItems: 'center',
  gap: 16,
  margin: '0 auto 8px',
};

const iconStyle: React.CSSProperties = { fontSize: 42, lineHeight: 1 };

const barTrack: React.CSSProperties = {
  position: 'relative',
  width: 220,
  height: 6,
  borderRadius: 3,
  background: '#e8eaf6',
  overflow: 'hidden',
};

const barFill: React.CSSProperties = {
  position: 'absolute',
  top: 0,
  left: '-40%',
  width: '40%',
  height: '100%',
  borderRadius: 3,
  background: '#1a237e',
};
