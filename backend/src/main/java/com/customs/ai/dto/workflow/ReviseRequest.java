package com.customs.ai.dto.workflow;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Step2-1 "수정" 요청. 사용자가 특정 문서의 내용을 고치면, 검토 단계(검증+문서간비교+규정검토)부터
 * 다시 수행한다 (생성/OCR은 다시 하지 않음 - 이미 확정된 내용을 기준으로 재검토만 한다).
 */
@Data
public class ReviseRequest {
    /** 문서 전체 내용을 교체하는 방식 (기존). 수정한 문서 종류 -> 수정된 내용(Markdown 또는 JSON 문자열). */
    private Map<String, String> updatedDocumentContents;

    /** 이슈 목록의 "수정" 버튼에서 발생하는 필드 단위 수정 (신규). 여러 개를 한 번에 보낼 수 있다. */
    private List<FieldEdit> fieldEdits;
}
