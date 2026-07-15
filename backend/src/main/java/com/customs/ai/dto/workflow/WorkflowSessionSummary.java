package com.customs.ai.dto.workflow;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 첫 화면(목록)에 보여줄 세션 요약. Project 테이블을 그대로 재사용해서 만든다 (별도 저장소 없음). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowSessionSummary {
    private String sessionId;
    private String title;
    private String exportCountry;
    private String importCountry;
    private String itemName;
    private String hsCode;
    private String status;
    private String createdAt;

    /** 최종 보고서가 이미 생성되어 있는지 (목록에서 "보고서 보기" 바로가기 표시용) */
    private boolean reportAvailable;

    /** 통관 결과(실제 제출일/완료일 등)가 이미 기입되어 있는지. */
    private boolean customsHistoryAvailable;
}
