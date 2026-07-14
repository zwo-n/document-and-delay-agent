package com.customs.ai.dto.workflow;

import lombok.Data;

/**
 * 이슈 목록의 "수정" 버튼 하나에서 발생하는 필드 단위 수정 요청.
 * field는 ValidationIssueDto.field 값을 그대로 재사용한다 (사용자가 본 이슈 화면의 필드명과 동일).
 */
@Data
public class FieldEdit {
    private String documentType;
    private String field;
    private String value;
}
