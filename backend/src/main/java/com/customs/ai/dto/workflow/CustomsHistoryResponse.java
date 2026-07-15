package com.customs.ai.dto.workflow;

import lombok.Builder;
import lombok.Data;

/** 통관 결과 조회 응답 (camelCase). 기입된 이력이 없으면 이 응답 자체가 null로 내려간다. */
@Data
@Builder
public class CustomsHistoryResponse {
    private String submittedAt;
    private String clearedAt;
    private Integer actualDurationDays;
    private boolean hasCorrectionRequest;
    private String correctionReason;
    private boolean rejected;
    private String memo;
}
