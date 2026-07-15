import React from 'react';
import { BrowserRouter, Routes, Route, Navigate, useLocation } from 'react-router-dom';
import StepProgressBar from './components/StepProgressBar';
import SessionListPage from './pages/SessionListPage';
import Step1BasicInfoPage from './pages/Step1BasicInfoPage';
import Step2AgentProgressPage from './pages/Step2AgentProgressPage';
import ReviewResultPage from './pages/ReviewResultPage';
import RevisionDecisionPage from './pages/RevisionDecisionPage';
import PredictionResultPage from './pages/PredictionResultPage';
import FinalReportPage from './pages/FinalReportPage';
import CustomsHistoryPage from './pages/CustomsHistoryPage';

// 목록(/)에서는 진행 바를 보여주지 않는다. 실제 워크플로우에 들어갔을 때(/new, /sessions/*)만 표시.
const STEP_BY_PATH: { match: RegExp; step: number }[] = [
  { match: /^\/new$/, step: 1 },
  { match: /\/progress$/, step: 2 },
  { match: /\/review$/, step: 3 },
  { match: /\/decision$/, step: 4 },
  { match: /\/prediction$/, step: 5 },
  { match: /\/report$/, step: 6 },
];

function CurrentStepProgressBar() {
  const location = useLocation();
  const found = STEP_BY_PATH.find((s) => s.match.test(location.pathname));
  if (!found) return null;
  return <StepProgressBar currentStep={found.step} />;
}

function App() {
  return (
    <BrowserRouter>
      <div style={{ minHeight: '100vh', background: '#f5f5f5' }}>
        <header style={{ background: '#1a237e', color: 'white', padding: '12px 24px', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <h1 style={{ fontSize: 18, fontWeight: 600 }}>
              <a href="/" style={{ color: 'white', textDecoration: 'none' }}>AI 수출 서류 생성/검토 워크플로우</a>
            </h1>
            <span style={{ fontSize: 12, opacity: 0.8 }}>Document Agent + Prediction Agent 통합 흐름 (신규 UI)</span>
          </div>
        </header>

        <CurrentStepProgressBar />

        <Routes>
          <Route path="/" element={<SessionListPage />} />
          <Route path="/new" element={<Step1BasicInfoPage />} />
          <Route path="/sessions/:sessionId/progress" element={<Step2AgentProgressPage />} />
          <Route path="/sessions/:sessionId/review" element={<ReviewResultPage />} />
          <Route path="/sessions/:sessionId/decision" element={<RevisionDecisionPage />} />
          <Route path="/sessions/:sessionId/prediction" element={<PredictionResultPage />} />
          <Route path="/sessions/:sessionId/report" element={<FinalReportPage />} />
          <Route path="/sessions/:sessionId/customs-history" element={<CustomsHistoryPage />} />
          <Route path="*" element={<Navigate to="/" />} />
        </Routes>
      </div>
    </BrowserRouter>
  );
}

export default App;
