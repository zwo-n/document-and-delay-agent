package com.customs.ai.dto.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Document Agent의 표준 응답 형식.
 * Agent가 어떤 Tool을 선택했든 항상 이 형태로 결과를 반환한다.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentResponse {

    /** 이번 요청에서 Agent가 수행한 작업 요약 (사람이 읽기 위한 한 줄~여러 줄 설명) */
    private String summary;

    /** Agent가 이번 요청에서 실제로 실행한 Tool 이름 목록 (실행 순서대로). 프론트 "상세 로그 보기" 패널용. */
    @Builder.Default
    private List<String> toolsExecuted = new ArrayList<>();

    /** 생성/검증 대상이 된 문서 종류 (예: "Commercial Invoice") */
    private String documentType;

    /** 발견된 오류(필수 항목 누락, 규정 위반 등) */
    @Builder.Default
    private List<ValidationIssueDto> errors = new ArrayList<>();

    /** 경고(참고용, 오류보다 낮은 심각도) */
    @Builder.Default
    private List<ValidationIssueDto> warnings = new ArrayList<>();

    /** 수정 제안 목록 */
    @Builder.Default
    private List<String> suggestions = new ArrayList<>();

    /** Document Generation 결과 (JSON + Markdown 둘 다) */
    private GeneratedDocumentDto generatedDocument;

    /** Cross Document Validation 결과 (여러 문서 간 비교) */
    private CrossValidationDto crossValidation;

    /** 이번 응답을 만들 때 참고한 Knowledge Base 근거 조각들 */
    @Builder.Default
    private List<String> references = new ArrayList<>();
}
