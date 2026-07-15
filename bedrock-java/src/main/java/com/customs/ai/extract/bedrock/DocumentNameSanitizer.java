package com.customs.ai.extract.bedrock;

import java.util.regex.Pattern;

/**
 * Bedrock Converse API의 {@code document.name} 제약(영숫자/공백/하이픈/괄호/대괄호,
 * 연속 공백 불가)에 맞는 안전한 문서 이름을 만들어내는 유틸.
 *
 * <p>Python extractor.py의 {@code _build_safe_doc_name()} / {@code _sanitize_template_doc_name()}
 * 두 함수를 그대로 옮긴 것이다.
 */
public final class DocumentNameSanitizer {

    private static final Pattern DISALLOWED_CHARS = Pattern.compile("[^0-9A-Za-z \\-()\\[\\]]");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s{2,}");
    private static final Pattern HAS_ALNUM = Pattern.compile("[0-9A-Za-z]");

    private DocumentNameSanitizer() {
    }

    /**
     * doc_type(schemas.py 의 영문 key)으로부터 안전한 문서 이름을 생성한다.
     * 예: "commercial_invoice" -&gt; "commercial-invoice"
     *
     * <p>기존에는 원본 PDF 파일명(한글 포함)을 정규식으로 치환해서 사용했으나,
     * "국내제조(포괄)확인서.pdf" 처럼 한글 사이에 괄호가 낀 파일명의 경우
     * 한글만 공백으로 치환되고 괄호는 남아 연속 공백이 발생해 ValidationException을
     * 유발했다. doc_type은 이미 영문 snake_case 이므로 이를 그대로 소스로 쓰면
     * 이런 문제 자체가 발생하지 않는다.
     */
    public static String buildSafeDocName(String docType) {
        String safe = docType.replace("_", "-").strip();
        safe = DISALLOWED_CHARS.matcher(safe).replaceAll("");
        safe = MULTI_SPACE.matcher(safe).replaceAll(" ").strip();
        return safe.isEmpty() ? "Document" : safe;
    }

    /**
     * doc_name이 명시적으로 주어지지 않았을 때, doc_label로부터 안전한 이름을
     * 만들어내는 fallback. 한글 라벨만 있고 괄호/특수문자만 남는 경우
     * (예: "국내제조(포괄)확인서" -&gt; "()")를 방어해, 알파벳/숫자가 하나도 남지
     * 않으면 안전한 기본값으로 대체한다.
     */
    public static String sanitizeTemplateDocName(String text) {
        String safe = DISALLOWED_CHARS.matcher(text).replaceAll("");
        safe = MULTI_SPACE.matcher(safe).replaceAll(" ").strip();
        if (!HAS_ALNUM.matcher(safe).find()) {
            return "Document Template";
        }
        return safe;
    }
}
