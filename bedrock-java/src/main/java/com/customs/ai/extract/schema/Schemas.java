package com.customs.ai.extract.schema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 문서 타입별 추출 스키마 정의.
 *
 * <p>Python bedrock/schemas.py를 그대로 옮긴 것이다.
 *
 * <ul>
 *   <li>BASE_SCHEMA: 모든 통관 서류가 공통으로 갖는 필드 (문서번호, 발행일, 발행기관 등)
 *   <li>DOCUMENT_SCHEMAS: 문서 타입(key)별 전체 스키마. BASE_SCHEMA를 복사한 뒤
 *       문서별 고유 필드를 확장(extend)하는 구조.
 * </ul>
 *
 * <p>우선 상업송장(commercial_invoice) / 포장명세서(packing_list) /
 * 수출신고서·수출신고필증(export_declaration) 3개만 상세 필드를 채웠고,
 * 나머지 6개 문서는 공통 필드만 가진 기본 틀만 정의했다 (원본과 동일).
 */
public final class Schemas {

    private Schemas() {
    }

    // -----------------------------------------------------------------
    // 공통(Base) 필드
    // -----------------------------------------------------------------

    public static DocSchema baseSchema() {
        DocSchema schema = new DocSchema();
        schema.put("document_number", new FieldSchema("string", true,
                "문서번호 (해당 서류에 부여된 고유 식별 번호. 예: 송장번호/신고번호/증명서번호 등)"));
        schema.put("issue_date", new FieldSchema("string", true,
                "발행일 (YYYY-MM-DD 형식)"));
        schema.put("issuer", new FieldSchema("string", false,
                "발행기관 또는 발행인"));
        schema.put("remarks", new FieldSchema("string", false,
                "기타 특기사항 / 비고"));
        return schema;
    }

    /** BASE_SCHEMA를 복사한 뒤 문서별 고유 필드로 확장한 스키마를 반환한다. */
    @SafeVarargs
    public static DocSchema extendSchema(Map<String, FieldSchema>... extraFieldsList) {
        DocSchema schema = baseSchema();
        for (Map<String, FieldSchema> extra : extraFieldsList) {
            for (Map.Entry<String, FieldSchema> entry : extra.entrySet()) {
                schema.put(entry.getKey(), entry.getValue().deepCopy());
            }
        }
        return schema;
    }

    // -----------------------------------------------------------------
    // 상세 스키마 (3종)
    // -----------------------------------------------------------------

    private static DocSchema invoiceItemSchema() {
        DocSchema schema = new DocSchema();
        schema.put("hs_code", new FieldSchema("string", false, "HS Code (품목분류번호)"));
        schema.put("description", new FieldSchema("string", true, "품명/품목 설명"));
        schema.put("quantity", new FieldSchema("number", true, "수량"));
        schema.put("unit", new FieldSchema("string", false, "수량 단위 (예: EA, SET, KG)"));
        schema.put("unit_price", new FieldSchema("number", false, "단가"));
        schema.put("amount", new FieldSchema("number", true, "금액 (수량 x 단가)"));
        schema.put("origin_country", new FieldSchema("string", false, "원산지 국가"));
        return schema;
    }

    public static DocSchema commercialInvoiceSchema() {
        Map<String, FieldSchema> extra = new LinkedHashMap<>();
        extra.put("invoice_number", new FieldSchema("string", true,
                "송장번호 (document_number와 동일한 값이어도 무방)"));
        extra.put("invoice_date", new FieldSchema("string", true,
                "송장 발행일 (YYYY-MM-DD)"));
        extra.put("seller_name", new FieldSchema("string", true, "수출자(판매자) 상호"));
        extra.put("seller_address", new FieldSchema("string", false, "수출자(판매자) 주소"));
        extra.put("buyer_name", new FieldSchema("string", true, "수입자(구매자) 상호"));
        extra.put("buyer_address", new FieldSchema("string", false, "수입자(구매자) 주소"));
        extra.put("incoterms", new FieldSchema("string", false,
                "인코텀즈 조건 (예: FOB, CIF, EXW)"));
        extra.put("currency", new FieldSchema("string", true, "결제 통화 (예: USD, KRW)"));
        extra.put("payment_terms", new FieldSchema("string", false,
                "결제 조건 (예: T/T 30 days)"));
        extra.put("port_of_loading", new FieldSchema("string", false, "선적항/출발지"));
        extra.put("port_of_discharge", new FieldSchema("string", false, "도착항/목적지"));
        extra.put("total_amount", new FieldSchema("number", true, "총 금액"));
        extra.put("items", new FieldSchema("array", true, "품목 리스트", invoiceItemSchema()));
        return extendSchema(extra);
    }

    private static DocSchema packingItemSchema() {
        DocSchema schema = new DocSchema();
        schema.put("item_name", new FieldSchema("string", true, "품명"));
        schema.put("hs_code", new FieldSchema("string", false, "HS Code (품목분류번호)"));
        schema.put("quantity", new FieldSchema("number", true, "수량"));
        schema.put("unit", new FieldSchema("string", false, "수량 단위"));
        schema.put("package_type", new FieldSchema("string", false,
                "포장 형태 (예: Carton, Pallet)"));
        schema.put("package_count", new FieldSchema("number", false,
                "포장 개수(박스 수 등)"));
        schema.put("net_weight", new FieldSchema("number", false, "순중량"));
        schema.put("gross_weight", new FieldSchema("number", false, "총중량"));
        return schema;
    }

    public static DocSchema packingListSchema() {
        Map<String, FieldSchema> extra = new LinkedHashMap<>();
        extra.put("packing_list_number", new FieldSchema("string", true,
                "포장명세서 번호 (document_number와 동일한 값이어도 무방)"));
        extra.put("shipper_name", new FieldSchema("string", true, "송하인(수출자) 상호"));
        extra.put("shipper_address", new FieldSchema("string", false, "송하인(수출자) 주소"));
        extra.put("consignee_name", new FieldSchema("string", true, "수하인(수입자) 상호"));
        extra.put("consignee_address", new FieldSchema("string", false, "수하인(수입자) 주소"));
        extra.put("vessel_name", new FieldSchema("string", false, "선박명/항공기명"));
        extra.put("voyage_no", new FieldSchema("string", false, "항차 번호"));
        extra.put("port_of_loading", new FieldSchema("string", false, "선적항"));
        extra.put("port_of_discharge", new FieldSchema("string", false, "도착항"));
        extra.put("total_packages", new FieldSchema("number", false, "총 포장 개수"));
        extra.put("total_gross_weight", new FieldSchema("number", false, "총 중량"));
        extra.put("total_net_weight", new FieldSchema("number", false, "총 순중량"));
        extra.put("weight_unit", new FieldSchema("string", false, "중량 단위 (예: KG)"));
        extra.put("total_volume", new FieldSchema("number", false, "총 부피(CBM 등)"));
        extra.put("volume_unit", new FieldSchema("string", false, "부피 단위"));
        extra.put("items", new FieldSchema("array", true, "포장 품목 리스트", packingItemSchema()));
        return extendSchema(extra);
    }

    private static DocSchema exportDeclarationItemSchema() {
        DocSchema schema = new DocSchema();
        schema.put("item_name", new FieldSchema("string", true, "품명"));
        schema.put("hs_code", new FieldSchema("string", true, "HS Code (품목분류번호)"));
        schema.put("quantity", new FieldSchema("number", true, "수량"));
        schema.put("unit", new FieldSchema("string", false, "수량 단위"));
        schema.put("unit_price", new FieldSchema("number", false, "단가"));
        schema.put("amount", new FieldSchema("number", true, "금액"));
        return schema;
    }

    public static DocSchema exportDeclarationSchema() {
        Map<String, FieldSchema> extra = new LinkedHashMap<>();
        extra.put("declaration_number", new FieldSchema("string", true,
                "수출신고번호 (document_number와 동일한 값이어도 무방)"));
        extra.put("declaration_date", new FieldSchema("string", true, "신고일 (YYYY-MM-DD)"));
        extra.put("exporter_name", new FieldSchema("string", true, "수출자(신고인) 상호"));
        extra.put("exporter_registration_number", new FieldSchema("string", false,
                "수출자 사업자등록번호/통관고유번호"));
        extra.put("manufacturer_name", new FieldSchema("string", false, "제조자 상호"));
        extra.put("destination_country", new FieldSchema("string", true, "수출(도착)국가"));
        extra.put("customs_office", new FieldSchema("string", false, "통관 세관명"));
        extra.put("export_type", new FieldSchema("string", false, "수출 종류/신고구분"));
        extra.put("payment_method", new FieldSchema("string", false, "결제 방법"));
        extra.put("transport_method", new FieldSchema("string", false, "운송 방법"));
        extra.put("currency", new FieldSchema("string", true, "결제 통화"));
        extra.put("total_amount", new FieldSchema("number", true, "총 금액"));
        extra.put("items", new FieldSchema("array", true, "수출 품목 리스트", exportDeclarationItemSchema()));
        return extendSchema(extra);
    }

    // -----------------------------------------------------------------
    // 기본 틀만 정의한 나머지 6개 문서 (담당자가 이후 상세화)
    // -----------------------------------------------------------------

    public static DocSchema priceDeclarationSchema() {
        return extendSchema();
    }

    public static DocSchema simplifiedExportDeclarationSchema() {
        return extendSchema();
    }

    public static DocSchema tariffReductionApplicationSchema() {
        return extendSchema();
    }

    public static DocSchema domesticManufactureCertificateSchema() {
        return extendSchema();
    }

    public static DocSchema billOfLadingSchema() {
        return extendSchema();
    }

    public static DocSchema certificateOfOriginSchema() {
        return extendSchema();
    }

    // -----------------------------------------------------------------
    // 문서 타입 레지스트리
    // -----------------------------------------------------------------

    private static final Map<String, DocumentTypeInfo> DOCUMENT_SCHEMAS = buildRegistry();

    private static Map<String, DocumentTypeInfo> buildRegistry() {
        Map<String, DocumentTypeInfo> registry = new LinkedHashMap<>();
        registry.put("commercial_invoice", new DocumentTypeInfo(
                "상업송장",
                "수출자가 수입자에게 발행하는 상업송장(Commercial Invoice). 거래 품목, 금액, 결제 조건 등을 포함한다.",
                commercialInvoiceSchema()));
        registry.put("packing_list", new DocumentTypeInfo(
                "포장명세서",
                "선적 화물의 포장 단위별 품목, 수량, 중량 등을 명시하는 포장명세서(Packing List).",
                packingListSchema()));
        registry.put("export_declaration", new DocumentTypeInfo(
                "수출신고서·수출신고필증",
                "관세청에 제출하는 수출신고서 및 수리된 수출신고필증. 신고인, 품목, HS Code, 금액 등을 포함한다.",
                exportDeclarationSchema()));
        registry.put("price_declaration", new DocumentTypeInfo(
                "가격신고서",
                "수출 물품의 가격을 신고하는 가격신고서.",
                priceDeclarationSchema()));
        registry.put("simplified_export_declaration", new DocumentTypeInfo(
                "간이수출신고서",
                "소액/간이 수출 건에 대해 간소화된 절차로 제출하는 간이수출신고서.",
                simplifiedExportDeclarationSchema()));
        registry.put("tariff_reduction_application", new DocumentTypeInfo(
                "관세감면신청서",
                "관세 감면을 신청하기 위해 제출하는 관세감면신청서.",
                tariffReductionApplicationSchema()));
        registry.put("domestic_manufacture_certificate", new DocumentTypeInfo(
                "국내제조(포괄)확인서",
                "물품이 국내에서 제조되었음을 포괄적으로 확인하는 국내제조(포괄)확인서.",
                domesticManufactureCertificateSchema()));
        registry.put("bill_of_lading", new DocumentTypeInfo(
                "선하증권",
                "해상 운송 계약 및 화물 인수를 증명하는 선하증권(Bill of Lading).",
                billOfLadingSchema()));
        registry.put("certificate_of_origin", new DocumentTypeInfo(
                "원산지증명서",
                "수출 물품의 원산지를 증명하는 원산지증명서(Certificate of Origin).",
                certificateOfOriginSchema()));
        return registry;
    }

    /**
     * 배치 테스트에서 사용할 테스트 문서 폴더의 파일명 -> 문서 타입 key 매핑.
     *
     * <p>실제 파일명과 반드시 일치해야 한다 (괄호, 쉼표, 공백 포함).
     * 폴더명은 실제 워크스페이스 기준 "테스트_검증용 문서" (밑줄)이며,
     * 이 매핑 자체는 폴더명과 무관하게 파일명만 다룬다.
     */
    public static final Map<String, String> FILENAME_TO_DOC_TYPE = buildFilenameMapping();

    private static Map<String, String> buildFilenameMapping() {
        Map<String, String> mapping = new LinkedHashMap<>();
        mapping.put("상업송장.pdf", "commercial_invoice");
        mapping.put("포장명세서.pdf", "packing_list");
        mapping.put("수출신고서, 수출신고필증.pdf", "export_declaration");
        mapping.put("가격신고서.pdf", "price_declaration");
        mapping.put("간이수출신고서.pdf", "simplified_export_declaration");
        mapping.put("관세감면신청서.pdf", "tariff_reduction_application");
        mapping.put("국내제조(포괄)확인서.pdf", "domestic_manufacture_certificate");
        mapping.put("선하증권(Bill of Lading).pdf", "bill_of_lading");
        mapping.put("원산지증명서.pdf", "certificate_of_origin");
        return mapping;
    }

    /** doc_type key에 해당하는 {label, description, schema} 정보를 반환한다. */
    public static DocumentTypeInfo getDocumentType(String docType) {
        DocumentTypeInfo info = DOCUMENT_SCHEMAS.get(docType);
        if (info == null) {
            throw new UnknownDocumentTypeException(docType);
        }
        return info;
    }

    /** doc_type key에 해당하는 필드 스키마를 반환한다. */
    public static DocSchema getSchema(String docType) {
        return getDocumentType(docType).getSchema();
    }

    /** 정의된 모든 문서 타입 key 목록을 반환한다. */
    public static List<String> listDocTypes() {
        return List.copyOf(DOCUMENT_SCHEMAS.keySet());
    }
}
