export interface ExportCase {
  id: number;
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
}

export type ExportCaseStatus =
  | 'draft'
  | 'review_pending'
  | 'review_completed'
  | 'needs_correction'
  | 'customs_cleared';

export interface RequiredDocument {
  id: number;
  document_type: string;
  required: boolean;
  reason: string;
  regulation_reference: string;
  source: 'ai' | 'manual';
}

export interface GeneratedDocument {
  id: number;
  document_type: string;
  content: string;
  version: number;
  created_at: string;
}

export interface UploadedDocument {
  id: number;
  file_name: string;
  file_type: string;
  document_type: string | null;
  ocr_text: string;
  uploaded_at: string;
}

export interface ValidationIssue {
  id: number;
  export_case_id: number;
  document_id: number | null;
  severity: 'high' | 'medium' | 'low';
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

export interface ReviewReport {
  id: number;
  summary: string;
  risk_score: number;
  risk_level: string;
  final_decision: string;
  report_content: string;
  created_at: string;
}

export interface CustomsHistory {
  id: number;
  submitted_at: string | null;
  cleared_at: string | null;
  actual_duration_days: number | null;
  has_correction_request: boolean;
  correction_reason: string | null;
  rejected: boolean;
  memo: string | null;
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
