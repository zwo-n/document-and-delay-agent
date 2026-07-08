import React from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import Dashboard from './pages/Dashboard';
import ExportCaseCreate from './pages/ExportCaseCreate';
import ExportCaseDetail from './pages/ExportCaseDetail';

function App() {
  return (
    <BrowserRouter>
      <div style={{ minHeight: '100vh', background: '#f5f5f5' }}>
        {/* 헤더 */}
        <header style={{ background: '#1a237e', color: 'white', padding: '12px 24px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <h1 style={{ fontSize: 18, fontWeight: 600 }}>AI 통관 서류 자동 작성 및 검토</h1>
          <span style={{ fontSize: 12, opacity: 0.8 }}>⚠️ 본 서비스는 검토 보조 도구이며, 실제 법률/통관 판단을 대체하지 않습니다.</span>
        </header>

        <Routes>
          <Route path="/" element={<Dashboard />} />
          <Route path="/cases/new" element={<ExportCaseCreate />} />
          <Route path="/cases/:id" element={<ExportCaseDetail />} />
          <Route path="*" element={<Navigate to="/" />} />
        </Routes>
      </div>
    </BrowserRouter>
  );
}

export default App;
