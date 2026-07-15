package com.customs.ai.dto.workflow;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 세션 상세 (목록에서 특정 건을 클릭했을 때). 지금까지 어디까지 진행됐는지 판단할 수 있는
 * 플래그들을 함께 내려줘서, 프론트가 "이어서 진행" 버튼을 어디로 보낼지 결정할 수 있게 한다.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowSessionDetail {
    private String sessionId;
    private String title;
    private String exportCountry;
    private String importCountry;
    private String itemName;
    private String hsCode;
    private Integer quantity;
    private String unit;
    private Double totalPrice;
    private String currency;
    private String status;
    private String createdAt;

    private int documentCount;
    private boolean hasReviewedIssues;
    private boolean predictionAvailable;
    private boolean reportAvailable;
    private boolean customsHistoryAvailable;
}
