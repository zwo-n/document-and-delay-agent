package com.customs.ai.dto.workflow;

import lombok.Data;

/**
 * Step1 기본정보 입력 요청. 내부적으로 {@code ProjectService.create}가 기대하는
 * snake_case Map으로 변환해서 그대로 전달한다 (Project 모델/DynamoDB 스키마 재사용).
 */
@Data
public class WorkflowSessionCreateRequest {
    private String title;
    private String exportCountry;
    private String importCountry;
    private String itemName;
    private String hsCode;
    private String productDescription;
    private Integer quantity;
    private String unit;
    private Double totalPrice;
    private String currency;
    private String originCountry;
    private String transportMode;
    private String departurePort;
    private String arrivalPort;
    private String exporterInfo;
    private String importerInfo;
    private String notes;
}
