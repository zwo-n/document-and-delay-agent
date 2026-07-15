import type { ValidationIssue } from '../types';

/**
 * 검토 이슈 중 대부분이 "누락" 계열이라, 문서 10개에 걸쳐 같은 개념(수출자 이름, 원산지 등)이
 * 문서마다 중복으로 뜨는 경우가 많다. 이슈 하나하나에 "수정" 버튼을 누르게 하는 대신,
 * 같은 개념으로 묶어서 값을 한 번만 입력받고 그 값을 관련된 모든 (문서, 필드)에 동시 적용한다.
 *
 * 문서/서식마다 필드명 표기가 제각각이라(예: "Exporter Name" / "exporter_name" / "수출자 이름"),
 * field + message 텍스트를 정규화한 뒤 아래 개념 키워드 목록으로 매칭한다. 매칭되는 개념이 없으면
 * 정규화한 field 텍스트 자체를 그룹 키로 써서 "완전히 같은 필드명"인 것들만이라도 묶는다.
 */

export interface FieldInstance {
  documentType: string;
  field: string;
}

export interface MissingFieldGroup {
  key: string;
  label: string;
  instances: FieldInstance[];
  /** 그룹에 속한 이슈 중 하나의 suggestion(있으면) - 입력 placeholder로 참고용 표시 */
  sampleSuggestion?: string;
}

interface ConceptDef {
  key: string;
  label: string;
  keywords: string[];
}

const CONCEPTS: ConceptDef[] = [
  { key: 'exporter_name', label: '수출자 이름', keywords: ['exportername', '수출자이름', '수출자명', '수출자상호', 'sellername', 'shippername'] },
  { key: 'exporter_address', label: '수출자 주소', keywords: ['exporteraddress', '수출자주소', 'selleraddress', 'shipperaddress'] },
  { key: 'exporter_contact', label: '수출자 연락처', keywords: ['exporterphone', 'exportercontact', '수출자연락처', '수출자전화'] },
  { key: 'importer_name', label: '수입자(수하인) 이름', keywords: ['importername', 'consigneename', 'buyername', '수입자이름', '수입자명', '수하인이름', '수하인명'] },
  { key: 'importer_address', label: '수입자(수하인) 주소', keywords: ['importeraddress', 'consigneeaddress', 'buyeraddress', '수입자주소', '수하인주소'] },
  { key: 'importer_contact', label: '수입자 연락처', keywords: ['importerphone', 'importercontact', '수입자연락처', '수입자전화'] },
  { key: 'origin_country', label: '원산지', keywords: ['origincountry', 'countryoforigin', '원산지', '원산지국가', '원산지국'] },
  { key: 'declaration_date', label: '신고일자', keywords: ['declarationdate', '신고일자', '신고일', '신고날짜'] },
  { key: 'certification_date', label: '인증(발급) 날짜', keywords: ['certificationdate', '인증날짜', '발급일', '발급일자', '인증일'] },
  { key: 'certification_place', label: '인증(발급) 장소', keywords: ['certificationplace', '인증장소', '발급장소'] },
  { key: 'certification_authority', label: '인증(발급) 기관', keywords: ['certificationauthority', '인증기관', '발급기관'] },
  { key: 'departure_port', label: '출발항/선적항', keywords: ['departureport', 'portofloading', '출발항', '선적항', '적재항'] },
  { key: 'arrival_port', label: '도착항/양륙항', keywords: ['arrivalport', 'portofdischarge', '도착항', '양륙항'] },
  { key: 'transport_mode', label: '운송 방식', keywords: ['transportmode', '운송방식', '운송수단', '운송형태'] },
  { key: 'container_no', label: '컨테이너 번호', keywords: ['containerno', '컨테이너번호'] },
  { key: 'total_weight', label: '총중량', keywords: ['totalweight', 'grossweight', '총중량'] },
  { key: 'total_packages', label: '총포장개수', keywords: ['totalpackages', '총포장개수', '포장개수'] },
  { key: 'freight', label: '운임', keywords: ['freight', '운임'] },
  { key: 'insurance', label: '보험료', keywords: ['insurance', '보험료'] },
  { key: 'payment_amount', label: '결제금액', keywords: ['paymentamount', '결제금액', '결제방법'] },
  { key: 'manufacturer', label: '제조자 정보', keywords: ['manufacturer', '제조자', '제조사'] },
  { key: 'business_license', label: '사업자등록번호', keywords: ['businesslicense', '사업자등록번호', '통관고유부호'] },
];

function normalize(s: string): string {
  return s.toLowerCase().replace(/[\s_\-.,()·:/]+/g, '');
}

/** 필드 하나(문서 하나의 이슈 하나)가 어떤 개념에 속하는지 판단한다. 없으면 null. */
function matchConcept(field: string, message: string): ConceptDef | null {
  const haystack = normalize(`${field} ${message}`);
  for (const concept of CONCEPTS) {
    if (concept.keywords.some((kw) => haystack.includes(normalize(kw)))) {
      return concept;
    }
  }
  return null;
}

/** 이슈가 "값이 없어서 입력을 요구해야 하는" 종류인지 판단한다 (규정 위반/형식 오류 등은 제외). */
function isMissingLikeIssue(issue: ValidationIssue): boolean {
  const t = normalize(`${issue.issueType} ${issue.message}`);
  return t.includes('missing') || t.includes('누락') || t.includes('required');
}

/**
 * 이슈 목록에서 "누락" 계열만 골라 개념 단위로 그룹핑한다.
 * field가 비어있는 이슈(문서 전체에 대한 일반 이슈 등)는 그룹핑 대상에서 제외한다.
 */
export function groupMissingFieldIssues(issues: ValidationIssue[]): MissingFieldGroup[] {
  const groups = new Map<string, MissingFieldGroup>();

  for (const issue of issues) {
    if (!issue.field || !isMissingLikeIssue(issue)) continue;

    const concept = matchConcept(issue.field, issue.message);
    const key = concept ? concept.key : `field:${normalize(issue.field)}`;
    const label = concept ? concept.label : issue.field;

    const existing = groups.get(key);
    const instance: FieldInstance = { documentType: issue.documentType, field: issue.field };

    if (existing) {
      // 같은 (documentType, field) 중복은 넣지 않는다.
      if (!existing.instances.some((i) => i.documentType === instance.documentType && i.field === instance.field)) {
        existing.instances.push(instance);
      }
      if (!existing.sampleSuggestion && issue.suggestion) existing.sampleSuggestion = issue.suggestion;
    } else {
      groups.set(key, { key, label, instances: [instance], sampleSuggestion: issue.suggestion || undefined });
    }
  }

  // 영향받는 문서 수가 많은 순으로 정렬 (가장 광범위하게 누락된 정보를 먼저 보여줌)
  return Array.from(groups.values()).sort((a, b) => b.instances.length - a.instances.length);
}
