package com.customs.ai.knowledgebase;

/**
 * Bedrock Knowledge Base가 사용하는 S3 문서 분류 체계.
 * 각 값은 {@code knowledge-base/} 루트 Prefix를 기준으로 한 상대 경로를 가진다.
 *
 * <p>이 enum이 Knowledge Base 폴더 구조의 단일 진실 공급원(source of truth)이다.
 * <ul>
 *   <li>{@link KnowledgeBasePrefixService}는 이 enum을 기반으로 S3 가상 폴더(Prefix)를 생성한다.</li>
 *   <li>{@link KnowledgeBaseUploadService}는 이 enum을 기반으로 PDF 등 문서를 올바른 위치에 업로드한다.</li>
 * </ul>
 *
 * <p>새로운 국가/품목/분류를 추가하려면 이 enum에 값 하나만 추가하면 되며,
 * Prefix 생성과 업로드 대상 검증 로직은 별도 수정 없이 자동으로 반영된다.
 * 상위 디렉터리(예: {@code countries}, {@code countries/japan})는 leaf 경로로부터
 * {@link KnowledgeBasePrefixService}가 자동으로 계산하므로 별도로 선언하지 않는다.
 */
public enum KnowledgeBaseCategory {

    // === common/export/ ===
    COMMON_EXPORT_PROCESS("common/export/process"),
    COMMON_EXPORT_TRADE_DOCUMENTS("common/export/trade_documents"),
    COMMON_EXPORT_TEMPLATES("common/export/templates"),
    COMMON_EXPORT_FAQ("common/export/faq"),

    // === common/ ===
    COMMON_HS_CODE("common/hs_code"),
    COMMON_INCOTERMS("common/incoterms"),
    COMMON_TRADE_TERMS("common/trade_terms"),
    COMMON_CUSTOMS("common/customs"),

    // === countries/japan/cosmetics/ ===
    JAPAN_COSMETICS_PROCESS("countries/japan/cosmetics/process"),
    JAPAN_COSMETICS_REGULATIONS("countries/japan/cosmetics/regulations"),
    JAPAN_COSMETICS_PRODUCT_DOCUMENTS("countries/japan/cosmetics/product_documents"),
    JAPAN_COSMETICS_TEMPLATES("countries/japan/cosmetics/templates"),
    JAPAN_COSMETICS_FAQ("countries/japan/cosmetics/faq"),

    // === countries/japan/ (품목 세분화 이전 placeholder) ===
    JAPAN_FOOD("countries/japan/food"),
    JAPAN_MEDICAL("countries/japan/medical"),

    // === countries/ (국가 세분화 이전 placeholder) ===
    USA("countries/usa"),
    CHINA("countries/china"),
    EU("countries/eu");

    private final String relativePath;

    KnowledgeBaseCategory(String relativePath) {
        this.relativePath = relativePath;
    }

    /** {@code knowledge-base/} 루트 기준 상대 경로 (예: {@code "countries/japan/cosmetics/regulations"}). */
    public String getRelativePath() {
        return relativePath;
    }
}
