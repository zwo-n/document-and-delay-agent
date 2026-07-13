package com.customs.ai.dto;

import lombok.Data;

@Data
public class RequiredDocumentCreateRequest {
    private String documentType;
    private Boolean required = true;
    private String reason;
}
