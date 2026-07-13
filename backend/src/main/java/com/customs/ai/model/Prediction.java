package com.customs.ai.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;

/**
 * DynamoDB 테이블: Predictions
 * PK: project_id
 * Delay Prediction Process(규칙기반, 추후 SageMaker)의 지연 위험도 예측 결과.
 */
@DynamoDbBean
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Prediction {

    private String projectId;

    /** 0.0 ~ 1.0 사이 위험도 점수 */
    private Double risk;

    private Integer expectedDays;
    private String reason;
    private String modelVersion;
    private String createdAt;

    @DynamoDbPartitionKey
    @DynamoDbAttribute("project_id")
    public String getProjectId() {
        return projectId;
    }

    @DynamoDbAttribute("risk")
    public Double getRisk() {
        return risk;
    }

    @DynamoDbAttribute("expected_days")
    public Integer getExpectedDays() {
        return expectedDays;
    }

    @DynamoDbAttribute("reason")
    public String getReason() {
        return reason;
    }

    @DynamoDbAttribute("model_version")
    public String getModelVersion() {
        return modelVersion;
    }

    @DynamoDbAttribute("created_at")
    public String getCreatedAt() {
        return createdAt;
    }
}
