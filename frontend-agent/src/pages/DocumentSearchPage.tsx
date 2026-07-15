import React, { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { searchKnowledgeBase } from '../api/client';

/**
 * "문서 검색" 화면. 정적 템플릿 목록을 보여주는 게 아니라, 사용자가 입력한 질의를
 * Document Agent(KNOWLEDGE_SEARCH Tool)로 보내 Bedrock Knowledge Base를 RAG 방식으로
 * 검색하고, 검색된 근거 조각(regulation/템플릿/필수항목 텍스트)을 결과로 보여준다.
 * 랜딩 화면의 검색 카드(SearchBarCard)에서 입력한 질의는 ?q= 쿼리 파라미터로 넘어오고,
 * 이 화면은 진입 시 그 질의로 바로 검색을 실행한다. 이 화면 안에서 재검색도 가능하다.
 */
export default function DocumentSearchPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [query, setQuery] = useState(searchParams.get('q') || '');
  const [searchedQuery, setSearchedQuery] = useState<string | null>(null);
  const [results, setResults] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const runSearch = async (q: string) => {
    setLoading(true);
    setError(null);
    try {
      const res = await searchKnowledgeBase(q);
      setResults(res.data.references || []);
      setSearchedQuery(q);
    } catch (err) {
      console.error(err);
      setError('검색 중 오류가 발생했습니다. 잠시 후 다시 시도해주세요.');
      setResults([]);
      setSearchedQuery(q);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    const initialQuery = searchParams.get('q');
    if (initialQuery && initialQuery.trim()) {
      runSearch(initialQuery.trim());
    }
    // 진입 시 한 번만 자동 검색한다. 이후 재검색은 handleSearch(폼 제출)로만 처리한다.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const handleSearch = (e: React.FormEvent) => {
    e.preventDefault();
    const q = query.trim();
    if (!q) return;
    runSearch(q);
  };

  const hasSearched = searchedQuery !== null;

  return (
    <div style={{ maxWidth: 720, margin: '0 auto', padding: '24px 24px 48px' }}>
      <div style={{ marginBottom: 16 }}>
        <span onClick={() => navigate('/')} style={backLink}>← 처음으로</span>
      </div>

      <div style={{ ...heroWrap, marginTop: hasSearched ? 8 : 96, marginBottom: hasSearched ? 32 : 96 }}>
        <div style={{ textAlign: 'center', marginBottom: 24 }}>
          <div style={{ fontSize: 32, marginBottom: 8 }}>📄🔍</div>
          <h2 style={{ fontSize: 20, margin: 0 }}>어떤 통관 서류가 궁금하세요?</h2>
          <p style={{ color: '#666', fontSize: 13, marginTop: 8 }}>
            규정, 필요 서류, 작성 방법 등을 자연어로 물어보면 관련 근거 자료를 찾아드립니다.
          </p>
        </div>

        <form onSubmit={handleSearch} style={searchBarForm}>
          <span style={{ fontSize: 16, color: '#888' }}>🔍</span>
          <input
            style={searchInput}
            placeholder="예: 화장품 수출 시 필요한 서류가 뭐야?"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            autoFocus
          />
          <button type="submit" style={searchBtn} disabled={loading || !query.trim()}>
            {loading ? '검색 중...' : '검색'}
          </button>
        </form>
      </div>

      {hasSearched && (
        <section>
          {loading ? (
            <p style={{ color: '#888', fontSize: 14, textAlign: 'center' }}>Knowledge Base에서 검색하고 있습니다...</p>
          ) : error ? (
            <div style={{ textAlign: 'center', padding: 40, color: '#c62828' }}>
              <p style={{ fontSize: 14 }}>{error}</p>
            </div>
          ) : (
            <>
              <p style={{ fontSize: 13, color: '#888', marginBottom: 16 }}>
                "{searchedQuery}"에 대한 검색 결과 {results.length}건
              </p>

              {results.length === 0 ? (
                <div style={{ textAlign: 'center', padding: 40, color: '#888', background: 'white', borderRadius: 8, border: '1px dashed #ddd' }}>
                  <p style={{ fontSize: 14, margin: 0 }}>관련된 근거 자료를 찾지 못했습니다. 다른 키워드로 다시 검색해보세요.</p>
                </div>
              ) : (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
                  {results.map((chunk, idx) => (
                    <ResultCard key={idx} index={idx + 1} text={chunk} />
                  ))}
                </div>
              )}
            </>
          )}
        </section>
      )}
    </div>
  );
}

function ResultCard({ index, text }: { index: number; text: string }) {
  return (
    <div style={resultCard}>
      <span style={resultBadge}>#{index}</span>
      <p style={{ margin: 0, fontSize: 14, lineHeight: 1.6, color: '#333', whiteSpace: 'pre-wrap' }}>{text}</p>
    </div>
  );
}

const backLink: React.CSSProperties = { fontSize: 13, color: '#1a237e', textDecoration: 'underline', cursor: 'pointer' };

const heroWrap: React.CSSProperties = {
  display: 'flex', flexDirection: 'column', alignItems: 'center',
  transition: 'margin 0.2s ease',
};

const searchBarForm: React.CSSProperties = {
  width: '100%', maxWidth: 560, display: 'flex', alignItems: 'center', gap: 8,
  padding: '12px 20px', border: '1px solid #ddd', borderRadius: 24, boxShadow: '0 1px 4px rgba(0,0,0,0.08)',
  background: 'white',
};

const searchInput: React.CSSProperties = {
  flex: 1, border: 'none', outline: 'none', fontSize: 14, background: 'transparent',
};

const searchBtn: React.CSSProperties = {
  padding: '8px 18px', background: '#1a237e', color: 'white', border: 'none', borderRadius: 16,
  cursor: 'pointer', fontSize: 13, fontWeight: 600, whiteSpace: 'nowrap',
};

const resultCard: React.CSSProperties = {
  display: 'flex', gap: 12, padding: '16px 20px', background: 'white', borderRadius: 8,
  boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
};

const resultBadge: React.CSSProperties = {
  flexShrink: 0, fontSize: 12, fontWeight: 600, color: '#1a237e', background: '#e8eaf6',
  borderRadius: 12, padding: '2px 8px', height: 20, lineHeight: '20px',
};
