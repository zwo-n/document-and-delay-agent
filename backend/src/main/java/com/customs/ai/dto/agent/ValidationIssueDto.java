package com.customs.ai.dto.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** ValidationTool/ConsistencyValidationTool이 찾아낸 이슈 하나. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValidationIssueDto {

    /** high | medium | low */
    private String severity;

    /** 이슈 분류 키 (예: missing_field, regulation_violation, invalid_format) */
    private String issueType;

    /** 어떤 문서에서 발견됐는지 (Cross Document Validation에서 특히 중요) */
    private String documentType;

    /** 문제가 된 필드명 (있는 경우) */
    private String field;

    /** 문제 설명 */
    private String message;

    /** 근거 규정/규칙 (Knowledge Base 검색 결과에서 인용) */
    private String regulationReference;

    /** 수정 제안 */
    private String suggestion;

    /** 자동 수정 가능 여부 */
    private boolean autoFixable;

    /**
     * true면 사용자가 반드시 입력해야 하는 값이다 (예: Python 문서 생성기(generate_document.py)가
     * 요구하는 필드인데 exportContext/LLM으로도 채우지 못한 경우). 프론트는 이 값이 true인 이슈를
     * 일반 경고/제안과 구분해 "필수 입력" 배지로 표시해야 한다.
     */
    private boolean required;
}
