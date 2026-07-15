import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { listSessions, getSessionDetail } from '../api/client';
import type { WorkflowSessionSummary } from '../types';
import ActionCard from '../components/ActionCard';
import SearchBar from '../components/SearchBar';
import TemplateBrowseSection from '../components/TemplateBrowseSection';
import { resolveResumePath } from '../utils/resolveResumePath';

/** 검색창과 "문서 생성" 버튼의 가로 폭을 통일하기 위한 값. */
const STACK_WIDTH = 660;

const STATUS_CONFIG: Record<string, { label: string; color: string; bg: string }> = {
  draft: { label: '작성 중', color: '#616161', bg: '#eeeeee' },
  review_pending: { label: '검토 대기', color: '#e65100', bg: '#fff3e0' },
  review_completed: { label: '검토 완료', color: '#1565c0', bg: '#e3f2fd' },
  needs_correction: { label: '수정 필요', color: '#c62828', bg: '#ffebee' },
  customs_cleared: { label: '통관 완료', color: '#2e7d32', bg: '#e8f5e9' },
};

const RECENT_LIMIT = 5;

/**
 * 새 첫 진입 화면. 큰 버튼 2개(문서 검색 / 문서 생성 및 검토하러 가기)를 배치하고,
 * 그 아래에 기존 SessionListPage의 목록을 축약한 "최근 작업 이어하기" 섹션을 둔다.
 * 전체 목록은 그대로 SessionListPage(/sessions)에서 볼 수 있다.
 */
export default function LandingPage() {
  const navigate = useNavigate();
  const [sessions, setSessions] = useState<WorkflowSessionSummary[]>([]);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    listSessions()
      .then((res) => setSessions(res.data))
      .catch((e) => console.error(e))
      .finally(() => setLoading(false));
  }, []);

  const handleOpen = async (sessionId: string) => {
    try {
      const res = await getSessionDetail(sessionId);
      navigate(resolveResumePath(sessionId, res.data));
    } catch (e) {
      console.error(e);
      navigate(`/sessions/${sessionId}/progress`);
    }
  };

  const recentSessions = sessions.slice(0, RECENT_LIMIT);

  return (
    <div style={{ maxWidth: 1000, margin: '0 auto', padding: '48px 24px' }}>
      <div style={{ textAlign: 'center', marginBottom: 40 }}>
        <h2 style={{ fontSize: 24, marginBottom: 8 }}>무엇을 도와드릴까요?</h2>
        <p style={{ color: '#666', fontSize: 14 }}>서류 양식을 둘러보거나, 새 수출 건의 서류를 생성/검토해보세요.</p>
      </div>

      <div
        style={{
          display: 'flex', flexDirection: 'column', alignItems: 'stretch',
          gap: 28, width: '100%', maxWidth: STACK_WIDTH, margin: '0 auto 56px',
        }}
      >
        <SearchBar onSearch={(q) => navigate(`/search?q=${encodeURIComponent(q)}`)} />
        <ActionCard
          icon="📝"
          title="문서 생성 및 검토하러 가기"
          description="새 수출 건의 서류를 만들고 검토합니다"
          onClick={() => navigate('/create')}
        />
      </div>

      <section>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
          <h3 style={{ fontSize: 16, margin: 0 }}>최근 작업 이어하기</h3>
          <span onClick={() => navigate('/sessions')} style={linkStyle}>전체보기 →</span>
        </div>

        {loading ? (
          <p style={{ color: '#888', fontSize: 14 }}>로딩 중...</p>
        ) : recentSessions.length === 0 ? (
          <div style={{ textAlign: 'center', padding: 32, color: '#888', background: 'white', borderRadius: 8, border: '1px dashed #ddd' }}>
            <p style={{ margin: 0, fontSize: 14 }}>최근 작업이 없습니다. 위 버튼으로 문서 생성을 시작해보세요.</p>
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            {recentSessions.map((s) => (
              <RecentSessionCard key={s.sessionId} session={s} onClick={() => handleOpen(s.sessionId)} />
            ))}
          </div>
        )}
      </section>

      <TemplateBrowseSection />
    </div>
  );
}

function RecentSessionCard({ session, onClick }: { session: WorkflowSessionSummary; onClick: () => void }) {
  const st = STATUS_CONFIG[session.status] || STATUS_CONFIG.draft;
  return (
    <div onClick={onClick} style={recentCard}>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
        <strong style={{ fontSize: 14 }}>{session.title}</strong>
        <span style={{ fontSize: 12, color: '#888' }}>
          {session.exportCountry} → {session.importCountry} · {session.itemName}
        </span>
      </div>
      <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
        <span style={{ padding: '4px 10px', borderRadius: 12, fontSize: 12, fontWeight: 600, color: st.color, background: st.bg }}>
          {st.label}
        </span>
        <span style={{ fontSize: 12, color: '#aaa' }}>{session.createdAt?.split('T')[0]}</span>
      </div>
    </div>
  );
}

const linkStyle: React.CSSProperties = { fontSize: 13, color: '#1a237e', textDecoration: 'underline', cursor: 'pointer' };

const recentCard: React.CSSProperties = {
  display: 'flex',
  justifyContent: 'space-between',
  alignItems: 'center',
  padding: '14px 18px',
  background: 'white',
  borderRadius: 8,
  boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
  cursor: 'pointer',
};
