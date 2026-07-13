package com.customs.ai.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondarySortKey;

/**
 * DynamoDB 테이블: Projects
 * PK: project_id
 * GSI "CountryItemIndex": country_item (PK) + created_at (SK)
 *
 * 스펙에 명시된 필드 외에, 화면에서 실제로 쓰는 부가 필드
 * (title, exportCountry, productDescription, unit, originCountry, transportMode,
 *  departurePort, arrivalPort, notes)와
 * 별도 History 테이블이 없어 Project 아이템에 얹은 통관 결과 필드
 * (hasCorrectionRequest, actualDurationDays, rejected, memo)를 추가로 갖는다.
 */
@DynamoDbBean
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Project {

    private String projectId;

    // 스펙 지정 필드
    private String country;        // 수입국 (import_country 역할)
    private String item;
    private String countryItem;    // country + "#" + item, GSI 파티션키
    private String hsCode;
    private Integer quantity;
    private Double totalPrice;
    private String currency;
    private String exporterInfo;   // JSON 문자열
    private String importerInfo;   // JSON 문자열
    private String status;         // draft/review_pending/review_completed/needs_correction/customs_cleared (프론트 값 유지)
    private String createdAt;      // ISO-8601 문자열
    private String updatedAt;
    private String summary;
    private String finalDecision;
    private String reportPath;     // S3 key, 예: report/report_1001.pdf

    // 화면에서 쓰는 부가 필드 (스펙엔 없지만 기존 기능 유지를 위해 추가)
    private String title;
    private String exportCountry;
    private String productDescription;
    private String unit;
    private String originCountry;
    private String transportMode;
    private String departurePort;
    private String arrivalPort;
    private String notes;

    // 별도 History 테이블이 없어 Project 아이템에 통합한 통관 결과 필드
    private Boolean hasCorrectionRequest;
    private Integer actualDurationDays;
    private Boolean rejected;
    private String memo;
    private String submittedAt;
    private String clearedAt;
    private String correctionReason;

    @DynamoDbPartitionKey
    @DynamoDbAttribute("project_id")
    public String getProjectId() {
        return projectId;
    }

    @DynamoDbSecondaryPartitionKey(indexNames = "country-item-createdAt-index")
    @DynamoDbAttribute("country_item")
    public String getCountryItem() {
        return countryItem;
    }

    @DynamoDbSecondarySortKey(indexNames = "country-item-createdAt-index")
    @DynamoDbAttribute("created_at")
    public String getCreatedAt() {
        return createdAt;
    }

    @DynamoDbAttribute("country")
    public String getCountry() {
        return country;
    }

    @DynamoDbAttribute("item")
    public String getItem() {
        return item;
    }

    @DynamoDbAttribute("hs_code")
    public String getHsCode() {
        return hsCode;
    }

    @DynamoDbAttribute("quantity")
    public Integer getQuantity() {
        return quantity;
    }

    @DynamoDbAttribute("total_price")
    public Double getTotalPrice() {
        return totalPrice;
    }

    @DynamoDbAttribute("currency")
    public String getCurrency() {
        return currency;
    }

    @DynamoDbAttribute("exporter_info")
    public String getExporterInfo() {
        return exporterInfo;
    }

    @DynamoDbAttribute("importer_info")
    public String getImporterInfo() {
        return importerInfo;
    }

    @DynamoDbAttribute("status")
    public String getStatus() {
        return status;
    }

    @DynamoDbAttribute("updated_at")
    public String getUpdatedAt() {
        return updatedAt;
    }

    @DynamoDbAttribute("summary")
    public String getSummary() {
        return summary;
    }

    @DynamoDbAttribute("final_decision")
    public String getFinalDecision() {
        return finalDecision;
    }

    @DynamoDbAttribute("report_path")
    public String getReportPath() {
        return reportPath;
    }

    @DynamoDbAttribute("title")
    public String getTitle() {
        return title;
    }

    @DynamoDbAttribute("export_country")
    public String getExportCountry() {
        return exportCountry;
    }

    @DynamoDbAttribute("product_description")
    public String getProductDescription() {
        return productDescription;
    }

    @DynamoDbAttribute("unit")
    public String getUnit() {
        return unit;
    }

    @DynamoDbAttribute("origin_country")
    public String getOriginCountry() {
        return originCountry;
    }

    @DynamoDbAttribute("transport_mode")
    public String getTransportMode() {
        return transportMode;
    }

    @DynamoDbAttribute("departure_port")
    public String getDeparturePort() {
        return departurePort;
    }

    @DynamoDbAttribute("arrival_port")
    public String getArrivalPort() {
        return arrivalPort;
    }

    @DynamoDbAttribute("notes")
    public String getNotes() {
        return notes;
    }

    @DynamoDbAttribute("has_correction_request")
    public Boolean getHasCorrectionRequest() {
        return hasCorrectionRequest;
    }

    @DynamoDbAttribute("actual_duration_days")
    public Integer getActualDurationDays() {
        return actualDurationDays;
    }

    @DynamoDbAttribute("rejected")
    public Boolean getRejected() {
        return rejected;
    }

    @DynamoDbAttribute("memo")
    public String getMemo() {
        return memo;
    }

    @DynamoDbAttribute("submitted_at")
    public String getSubmittedAt() {
        return submittedAt;
    }

    @DynamoDbAttribute("cleared_at")
    public String getClearedAt() {
        return clearedAt;
    }

    @DynamoDbAttribute("correction_reason")
    public String getCorrectionReason() {
        return correctionReason;
    }

    /** country_item 값을 country/item으로부터 계산해 채운다. */
    public void syncCountryItem() {
        if (country != null && item != null) {
            this.countryItem = country + "#" + item;
        }
    }
}
