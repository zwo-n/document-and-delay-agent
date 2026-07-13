package com.customs.ai.service;

/** DocumentService에서 쓰는 파일명 슬러그 변환 유틸. */
final class DocumentServiceUtil {

    private DocumentServiceUtil() {}

    /** "Commercial Invoice" -> "commercial_invoice" 형태로 S3 파일명에 쓸 수 있게 변환한다. */
    static String slug(String type) {
        if (type == null) return "document";
        String s = type.trim().toLowerCase()
                .replaceAll("[^a-z0-9가-힣]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        return s.isEmpty() ? "document" : s;
    }
}
