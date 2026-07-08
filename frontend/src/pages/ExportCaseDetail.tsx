import React, { useState, useEffect } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { exportCasesAPI } from '../api/client';
import type { ExportCase } from '../types';
import DocumentRecommendation from './DocumentRecommendation';
import DocumentGeneration from './DocumentGeneration';
import DocumentUpload from './DocumentUpload';
import DocumentValidation from './DocumentValidation';
import RiskPrediction from './RiskPrediction';
import ReviewReportPage from './ReviewReport';
import CustomsHistoryPage from './CustomsHistory';

const STEPS = [
  { key: 'info', label: '기본 정보' },
  { key: 'recommend', label: '서류 추천' },
  { key: 'generate', label: '서류 생성' },
  { key: 'upload', label: '서류 업로드' },
  { key: 'validate', label: '서류 검토' },
  { key: 'risk', label: '지연 위험도' },
  { key: 'report', label: '보고서' },
  { key: 'history', label: '통관 결과' },
];

export default function ExportCaseDetail() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [caseData, setCaseData] = useState<ExportCase | null>(null);
  const [activeStep, setActiveStep] = useState('info');
  const [loading, setLoading] = useState(true);

  const caseId = parseInt(id || '0');

  useEffect(() => { loadCase(); }, [caseId]);

  const loadCase = async () => {
    try {
      const res = await exportCasesAPI.get(caseId);
      setCaseData(res.data);
    } catch { navigate('/'); }
    finally { setLoading(false); }
  };

  if (loading) return <div style={{ padding: 40 }}>로딩 중...</div>;
  if (!caseData) return null;

  return (
    <div style={{ maxWidth: 1100, margin: '24px auto', padding: '0 24px' }}>
      <button onClick={() => navigate('/')} style={{ background: 'none', border: 'none', cursor: 'pointer', fontSize: 14, color: '#555', marginBottom: 12 }}>← 목록으로</button>
      <h2 style={{ marginBottom: 4 }}>{caseData.title}</h2>
      <p style={{ color: '#666', fontSize: 13, marginBottom: 20 }}>{caseData.export_country} → {caseData.import_country} | {caseData.item_name} | 상태: {caseData.status}</p>

      {/* Stepper */}
      <div style={{ display: 'flex', gap: 0, marginBottom: 24, overflow: 'auto' }}>
        {STEPS.map((step, i) => (
          <button key={step.key} onClick={() => setActiveStep(step.key)}
            style={{ padding: '10px 16px', border: 'none', cursor: 'pointer', fontSize: 13, fontWeight: activeStep === step.key ? 700 : 400,
              background: activeStep === step.key ? '#1a237e' : '#e8eaf6', color: activeStep === step.key ? 'white' : '#333',
              borderRadius: i === 0 ? '6px 0 0 6px' : i === STEPS.length-1 ? '0 6px 6px 0' : 0 }}>
            {i+1}. {step.label}
          </button>
        ))}
      </div>

      {/* Step Content */}
      <div style={{ background: 'white', padding: 24, borderRadius: 8, boxShadow: '0 1px 3px rgba(0,0,0,0.1)', minHeight: 300 }}>
        {activeStep === 'info' && <CaseInfo data={caseData} />}
        {activeStep === 'recommend' && <DocumentRecommendation caseId={caseId} />}
        {activeStep === 'generate' && <DocumentGeneration caseId={caseId} />}
        {activeStep === 'upload' && <DocumentUpload caseId={caseId} />}
        {activeStep === 'validate' && <DocumentValidation caseId={caseId} />}
        {activeStep === 'risk' && <RiskPrediction caseId={caseId} />}
        {activeStep === 'report' && <ReviewReportPage caseId={caseId} />}
        {activeStep === 'history' && <CustomsHistoryPage caseId={caseId} />}
      </div>
    </div>
  );
}

function CaseInfo({ data }: { data: ExportCase }) {
  const fields = [
    ['수출국', data.export_country], ['수입국', data.import_country],
    ['품목명', data.item_name], ['HS Code', data.hs_code],
    ['제품 설명', data.product_description],
    ['수량', data.quantity ? `${data.quantity} ${data.unit || ''}` : '-'],
    ['총 가격', data.total_price ? `${data.currency || 'USD'} ${data.total_price.toLocaleString()}` : '-'],
    ['원산지', data.origin_country || '미입력 ⚠️'],
    ['운송 방식', data.transport_mode], ['출발항', data.departure_port], ['도착항', data.arrival_port],
  ];
  return (
    <div>
      <h3 style={{ marginBottom: 16 }}>수출 건 기본 정보</h3>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px 24px' }}>
        {fields.map(([label, val]) => (
          <div key={label as string}><span style={{ fontSize: 12, color: '#888' }}>{label}</span><p style={{ margin: '2px 0 0', fontSize: 14 }}>{(val as string) || '-'}</p></div>
        ))}
      </div>
      {data.exporter_info && <div style={{ marginTop: 16 }}><span style={{ fontSize: 12, color: '#888' }}>수출자 정보</span><pre style={{ fontSize: 12, background: '#f5f5f5', padding: 8, borderRadius: 4 }}>{data.exporter_info}</pre></div>}
      {data.importer_info && <div style={{ marginTop: 8 }}><span style={{ fontSize: 12, color: '#888' }}>수입자 정보</span><pre style={{ fontSize: 12, background: '#f5f5f5', padding: 8, borderRadius: 4 }}>{data.importer_info}</pre></div>}
    </div>
  );
}
