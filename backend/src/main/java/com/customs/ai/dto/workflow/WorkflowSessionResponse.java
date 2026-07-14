package com.customs.ai.dto.workflow;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Step1 세션 생성 응답. sessionId는 기존 Project.projectId를 그대로 재사용한다 (신규 ID 개념 없음). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowSessionResponse {
    private String sessionId;
    private String title;
    private String status;
}
