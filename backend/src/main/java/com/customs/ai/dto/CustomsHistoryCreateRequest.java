package com.customs.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class CustomsHistoryCreateRequest {

    @JsonProperty("submitted_at")
    private String submittedAt;

    @JsonProperty("cleared_at")
    private String clearedAt;

    @JsonProperty("actual_duration_days")
    private Integer actualDurationDays;

    @JsonProperty("has_correction_request")
    private boolean hasCorrectionRequest = false;

    @JsonProperty("correction_reason")
    private String correctionReason;

    private boolean rejected = false;

    @JsonProperty("final_document_path")
    private String finalDocumentPath;

    private String memo;
}
