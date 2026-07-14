package com.customs.ai.agent;

import java.util.List;
import java.util.Map;

/**
 * Document Agent와 각 Tool이 사용하는 모든 프롬프트를 한 곳에 모아둔 템플릿 클래스.
 *
 * <p>프롬프트를 Tool/Service 코드에 흩어놓지 않고 이 클래스에 정적 메서드로만
 * 모아두면, 프롬프트 튜닝(문구 수정, 출력 형식 변경) 시 이 파일 하나만 보면 되고
 * 실제 Tool 로직과 프롬프트 문구가 뒤섞이지 않는다.
 */
public final class PromptTemplate {

    private PromptTemplate() {}

    // ============================================================
    // Agent 라우팅 (Tool 선택)
    // ============================================================

    /** Agent가 사용자 메시지를 보고 어떤 Tool(들)을 어떤 순서로 실행할지 스스로 판단하도록 하는 프롬프트. */
    public static String toolSelection(String userMessage, String availableTools) {
        return """
                당신은 수출입 통관 문서를 다루는 Document Agent입니다.
                사용자의 요청을 분석하여, 아래 나열된 Tool 중 어떤 것을 어떤 순서로 실행해야 하는지 결정하세요.

                === 사용 가능한 Tool 목록 ===
                %s

                === 사용자 요청 ===
                %s

                === 판단 기준 ===
                - 서류를 "만들어줘/생성해줘/작성해줘" 요청 -> KNOWLEDGE_SEARCH 후 GENERATE_DOCUMENT
                - "파일을 검토해줘/검증해줘/확인해줘" + 파일 업로드가 있으면 -> 파일이 이미지/이미지PDF인 경우 OCR 후 VALIDATION, 텍스트PDF/이미 OCR된 경우 VALIDATION만
                - 특정 두 개 이상 문서를 "비교해줘/맞는지 봐줘" 요청 -> CONSISTENCY_VALIDATION
                - 단순 질문(규정 문의 등) -> KNOWLEDGE_SEARCH만

                === 출력 형식 (JSON만 반환, 설명 문구 없이) ===
                {"tools": ["KNOWLEDGE_SEARCH", "GENERATE_DOCUMENT"], "reason": "판단 근거 1문장"}
                """.formatted(availableTools, userMessage);
    }

    // ============================================================
    // KnowledgeSearchTool
    // ============================================================

    /** 문서 생성에 필요한 정보(제출 서류, 규정, 작성 규칙, 템플릿, 필수 입력 항목)를 검색하기 위한 질의 문구. */
    public static String knowledgeSearchQueryForGeneration(String country, String item, String hsCode, String documentType) {
        return String.format(
                "%s로 %s(HS Code: %s) 수출 시 필요한 %s 서류의 작성 규칙, 필수 입력 항목, 규정 및 템플릿",
                country, item, hsCode == null || hsCode.isBlank() ? "미지정" : hsCode, documentType);
    }

    /** 검증 단계에서 규정/라벨/인증/HS Code/금지성분 조건을 찾기 위한 질의 문구. */
    public static String knowledgeSearchQueryForValidation(String country, String item, String hsCode, String documentType) {
        return String.format(
                "%s로 %s(HS Code: %s) 수출 시 %s 서류 제출 조건, 라벨링 조건, 필요 인증서, 금지 성분, 원산지 요건",
                country, item, hsCode == null || hsCode.isBlank() ? "미지정" : hsCode, documentType);
    }

    // ============================================================
    // GenerateDocumentTool
    // ============================================================

    /**
     * Knowledge Base 검색 결과(규정/템플릿/필수 항목)를 근거로 문서를 JSON+Markdown으로 생성하는 프롬프트.
     * 출력은 JSON 하나로 받고, 그 안에 "json"과 "markdown" 두 필드를 함께 담아 한 번의 호출로 둘 다 얻는다.
     */
    public static String generateDocument(String documentType, Map<String, Object> exportContext,
                                            List<String> knowledgeBaseContext) {
        return """
                당신은 수출입 통관 서류 작성 전문가입니다.
                아래 참고 자료(국가 규정, 작성 규칙, 서류 템플릿, 필수 입력 항목)와 수출 건 정보를 바탕으로
                '%s' 서류를 작성하세요.

                === 참고 자료 (Knowledge Base 검색 결과) ===
                %s

                === 수출 건 정보 ===
                %s

                === 작성 지침 ===
                - 참고 자료에 명시된 필수 입력 항목을 모두 포함하세요.
                - 참고 자료에 서류 템플릿 구조가 있다면 그 구조를 최대한 따르세요.
                - 값이 없는 필드는 빈 문자열("")로 두고, 임의로 지어내지 마세요.

                === 출력 형식 (JSON 하나만 반환, 다른 설명 없이) ===
                {
                  "json": { ... 서류의 구조화된 필드/값 ... },
                  "markdown": "# 문서 제목\\n\\n표/목록 형태의 사람이 읽기 좋은 Markdown 본문"
                }
                """.formatted(documentType, joinOrNone(knowledgeBaseContext), toJsonSafe(exportContext));
    }

    // ============================================================
    // ValidationTool
    // ============================================================

    /**
     * 업로드/생성 문서 하나를 검증하는 프롬프트.
     * 요구사항에 명시된 11개 검증 항목을 그대로 프롬프트에 명시해 LLM이 빠짐없이 확인하게 한다.
     */
    public static String validateDocument(String documentType, String documentContent,
                                           List<String> knowledgeBaseContext) {
        return """
                당신은 수출입 통관 서류 검증 전문가입니다.
                아래 규정/요건 자료를 근거로 제출된 서류를 검증하세요.

                === 규정/요건 자료 (Knowledge Base 검색 결과) ===
                %s

                === 검증 대상 서류 (%s) ===
                %s

                === 반드시 확인해야 하는 항목 ===
                1. 필수 항목 누락
                2. 규정 위반
                3. 잘못된 값
                4. 국가별 제출 조건
                5. 라벨 조건
                6. 인증서 필요 여부
                7. HS Code 조건
                8. 금지 성분 여부
                9. 원산지 정보
                10. 날짜 형식
                11. 수량/단위 형식

                === 출력 형식 (JSON 배열만 반환) ===
                이슈가 없으면 빈 배열 []을 반환하세요.
                이슈가 있으면 각 항목을:
                [{"severity": "high|medium|low", "issueType": "1~11 항목 중 해당 분류", "field": "문제 필드명",
                  "message": "문제 설명", "regulationReference": "근거 규정/조항", "suggestion": "수정 제안",
                  "autoFixable": false}]
                """.formatted(joinOrNone(knowledgeBaseContext), documentType, documentContent);
    }

    // ============================================================
    // ConsistencyValidationTool (Cross Document Validation)
    // ============================================================

    /**
     * 여러 문서를 상호 대조해 필드별 불일치를 표로 뽑아내는 프롬프트.
     * 비교 항목(회사명/주소/제품명/수량/총액/원산지/HS Code/날짜/송장번호)을 명시한다.
     */
    public static String crossDocumentValidation(Map<String, String> documentContentsByType) {
        StringBuilder docsBlock = new StringBuilder();
        documentContentsByType.forEach((type, content) ->
                docsBlock.append("--- ").append(type).append(" ---\n").append(content).append("\n\n"));

        return """
                당신은 수출입 통관 서류 간 정합성을 검증하는 전문가입니다.
                아래 여러 문서의 내용을 서로 비교하여, 문서 간 값이 다른 항목을 찾아주세요.

                === 비교 대상 문서 ===
                %s

                === 비교해야 하는 항목 ===
                - 회사명 (수출자/수입자)
                - 주소
                - 제품명
                - 수량
                - 총액
                - 원산지
                - HS Code
                - 날짜
                - 송장번호

                === 출력 형식 (JSON만 반환) ===
                {
                  "rows": [
                    {
                      "field": "비교 항목명",
                      "valuesByDocument": {"문서종류1": "값1", "문서종류2": "값2"},
                      "matched": false,
                      "note": "불일치 설명 (일치하면 빈 문자열)"
                    }
                  ]
                }
                각 비교 항목마다 하나의 행을 만들고, 문서에 해당 항목이 없으면 값에 "N/A"를 넣으세요.
                """.formatted(docsBlock.toString().trim());
    }

    // ============================================================
    // 공통 유틸
    // ============================================================

    private static String joinOrNone(List<String> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return "(관련 자료를 찾지 못했습니다. 일반적인 국제 통관 관행을 기준으로 작성하세요.)";
        }
        return String.join("\n\n---\n\n", chunks);
    }

    private static String toJsonSafe(Object obj) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }
}
