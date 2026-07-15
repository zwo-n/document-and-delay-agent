// templates/*.json (리포 루트)를 정적으로 복사해둔 문서 템플릿 목록.
// "전체 서류 양식 둘러보기" 섹션에서 어떤 서류 양식이 있는지 카드로 보여주는 용도로만 쓰인다.
// 백엔드 API 없이 빌드 시점에 번들되는 정적 데이터이므로, templates/*.json이 추가/변경되면
// 이 폴더도 함께 갱신해야 한다 (나중에 서버 관리가 필요해지면 API 방식으로 전환 예정).
// 이 데이터는 RAG 검색(SearchBar/DocumentSearchPage)과는 완전히 분리되어 있으며,
// 로컬 문자열 필터링에만 쓰인다.

import billOfLading from './bill_of_lading_template.json';
import certificateOfOrigin from './certificate_of_origin_template.json';
import commercialInvoice from './commercial_invoice_template.json';
import domesticManufactureCertificate from './domestic_manufacture_certificate_template.json';
import exportDeclaration from './export_declaration_template.json';
import packingList from './packing_list_template.json';
import priceDeclaration from './price_declaration_template.json';
import simplifiedExportDeclaration from './simplified_export_declaration_template.json';
import tariffReductionApplication from './tariff_reduction_application_template.json';

export interface DocumentTemplateField {
  field_name: string;
  field_key: string;
  data_type: string;
  description: string;
  is_repeated: boolean;
  fields?: DocumentTemplateField[];
}

export interface DocumentTemplate {
  /** templates/{key}_template.json 의 key. React key 및 카드 식별자로 사용. */
  key: string;
  document_type: string;
  fields: DocumentTemplateField[];
}

export const DOCUMENT_TEMPLATES: DocumentTemplate[] = [
  { key: 'bill_of_lading', ...billOfLading },
  { key: 'certificate_of_origin', ...certificateOfOrigin },
  { key: 'commercial_invoice', ...commercialInvoice },
  { key: 'domestic_manufacture_certificate', ...domesticManufactureCertificate },
  { key: 'export_declaration', ...exportDeclaration },
  { key: 'packing_list', ...packingList },
  { key: 'price_declaration', ...priceDeclaration },
  { key: 'simplified_export_declaration', ...simplifiedExportDeclaration },
  { key: 'tariff_reduction_application', ...tariffReductionApplication },
] as DocumentTemplate[];
