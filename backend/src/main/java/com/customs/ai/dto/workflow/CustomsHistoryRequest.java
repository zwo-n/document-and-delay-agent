package com.customs.ai.dto.workflow;

import lombok.Data;

/**
 * Step4(최종 보고서) 이후, 실제 통관 결과를 기입하는 요청.
 * 새 워크플로우(frontend-agent)용 camelCase DTO. 저장 로직은 기존
 * {@link com.customs.ai.service.HistoryService}(Projects 테이블에 직접 저장)를 그대로 재사용한다.
 */
@Data
public class CustomsHistoryRequest {
    private String submittedAt;
    private String clearedAt;
    private Integer actualDurationDays;
    private boolean hasCorrectionRequest;
    private String correctionReason;
    private boolean rejected;
    private String memo;
}
