package com.customs.ai.dto.workflow;

import com.customs.ai.dto.agent.CrossValidationDto;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Step2 Document Agent 실행 결과 (ReviewResultPage에서 그대로 렌더링).
 * Step2-1에서 재검토를 수행해도 동일한 형태로 다시 내려온다.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewResultResponse {
    private String sessionId;

    /** 이번 실행에서 새로 생성된 누락 서류 목록 (이미 있던 문서는 포함하지 않음) */
    private List<GeneratedDocumentDto> newlyGeneratedDocuments;

    /** 업로드/생성 여부와 관계없이 이번에 검토한 전체 문서 종류 목록 */
    private List<String> reviewedDocumentTypes;

    /** 처음 요청에서 빠져있던 필수 서류인데, 자동 생성도 못 한 것들 (Knowledge Base가 템플릿을 못 찾은 경우) */
    private List<String> stillMissingDocumentTypes;

    /** 검토한 문서들의 실제 현재 내용 (뷰어+다운로드용). 이슈 목록만으로는 "수정이 반영됐는지" 확인이 안 돼서 추가. */
    private List<WorkflowDocumentView> documents;

    private List<ValidationIssueDto> errors;
    private List<ValidationIssueDto> warnings;
    private CrossValidationDto crossValidation;
    private List<String> suggestions;
    private String summary;
}
