export interface ExportCase {
  id: string;
  title: string;
  export_country: string;
  import_country: string;
  item_name: string;
  hs_code: string | null;
  product_description: string | null;
  quantity: number | null;
  unit: string | null;
  total_price: number | null;
  currency: string | null;
  origin_country: string | null;
  transport_mode: string | null;
  departure_port: string | null;
  arrival_port: string | null;
  exporter_info: string | null;
  importer_info: string | null;
  notes: string | null;
  status: ExportCaseStatus;
  created_at: string | null;
  updated_at: string | null;
  summary: string | null;
  final_decision: string | null;
  report_path: string | null;
  submitted_at: string | null;
  cleared_at: string | null;
  actual_duration_days: number | null;
  has_correction_request: boolean | null;
  correction_reason: string | null;
  rejected: boolean | null;
  memo: string | null;
}

export type ExportCaseStatus =
  | 'draft'
  | 'review_pending'
  | 'review_completed'
  | 'needs_correction'
  | 'customs_cleared';

/** DynamoDB Documents 테이블 한 row. 추천/생성/업로드/검토 결과가 document_type 하나에 통합되어 있다. */
export interface ProjectDocument {
  id: string; // = document_type (테이블 SK)
  document_type: string;
  status: 'UPLOADED' | 'OCR_DONE' | 'VALIDATED' | 'GENERATED' | null;
  required: boolean | null;
  source: 'AI' | 'MANUAL' | null;
  s3_key: string | null;
  generated_s3_key: string | null;
  content: string | null; // generated_s3_key에서 읽어온 실제 내용 (백엔드가 조회해서 채워줌)
  ocr_text: string | null;
  reason: string | null;
  regulation_reference: string | null;
  version: number | null;
  file_name: string | null;
  file_type: string | null;
  created_at: string | null;
  updated_at: string | null;
  uploaded_at: string | null;
}

// 기존 화면 코드와의 호환을 위한 별칭
export type RequiredDocument = ProjectDocument;
export type GeneratedDocument = ProjectDocument;
export type UploadedDocument = ProjectDocument;

export interface ValidationIssue {
  document_type: string;
  _index: number;
  severity: 'HIGH' | 'MEDIUM' | 'LOW';
  issue_type: string;
  message: string;
  evidence: string | null;
  suggestion: string | null;
  auto_fixable: boolean;
  resolved: boolean;
}

export interface RiskPrediction {
  risk_score: number;
  risk_level: 'low' | 'medium' | 'high';
  reasons: string[];
  expected_issues: string[];
  expected_duration: string;
  total_issues: number;
  high_severity_count: number;
  medium_severity_count: number;
}

/** ReviewReport 생성/조회 응답은 이제 Project 전체 dict + report_content로 온다. */
export interface ReviewReport extends ExportCase {
  report_content: string | null;
}

export interface CustomsHistory {
  submitted_at: string | null;
  cleared_at: string | null;
  actual_duration_days: number | null;
  has_correction_request: boolean;
  correction_reason: string | null;
  rejected: boolean;
  memo: string | null;
}

// === Document Agent (Bedrock Agentic RAG) ===

/** Document Agent에 보내는 요청. message는 자유 형식 자연어. */
export interface AgentRequest {
  message: string;
  projectId?: string;
  country?: string;
  item?: string;
  hsCode?: string;
  documentType?: string;
  targetDocumentTypes?: string[];
}

export interface AgentValidationIssue {
  severity: string; // high | medium | low
  issueType: string;
  documentType: string;
  field: string;
  message: string;
  regulationReference: string;
  suggestion: string;
  autoFixable: boolean;
}

export interface AgentGeneratedDocument {
  documentType: string;
  json: Record<string, unknown>;
  markdown: string;
  projectId: string | null;
  s3Key: string | null;
  version: number | null;
}

export interface AgentCrossValidationRow {
  field: string;
  valuesByDocument: Record<string, string>;
  matched: boolean;
  note: string;
}

export interface AgentCrossValidation {
  comparedDocuments: string[];
  rows: AgentCrossValidationRow[];
  hasMismatch: boolean;
}

/** Document Agent 표준 응답 형식. Agent가 어떤 Tool을 선택했든 항상 이 형태로 온다. */
export interface AgentResponse {
  summary: string;
  toolsExecuted: string[];
  documentType: string | null;
  errors: AgentValidationIssue[];
  warnings: AgentValidationIssue[];
  suggestions: string[];
  generatedDocument: AgentGeneratedDocument | null;
  crossValidation: AgentCrossValidation | null;
  references: string[];
}

export interface ExportCaseCreateData {
  title: string;
  export_country: string;
  import_country: string;
  item_name: string;
  hs_code?: string;
  product_description?: string;
  quantity?: number;
  unit?: string;
  total_price?: number;
  currency?: string;
  origin_country?: string;
  transport_mode?: string;
  departure_port?: string;
  arrival_port?: string;
  exporter_info?: string;
  importer_info?: string;
  notes?: string;
}
