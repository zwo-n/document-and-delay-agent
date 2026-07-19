package com.customs.ai.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey;
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey;

/**
 * DynamoDB 테이블: Documents
 * PK: project_id, SK: document_type
 *
 * 기존 JPA의 RequiredDocument(추천서류) + GeneratedDocument(생성서류) +
 * UploadedDocument(업로드서류) + ValidationIssue(검토결과)를 문서 종류 하나의
 * row로 통합한 구조. document_type = "GENERAL"은 프로젝트 전체(특정 서류에
 * 속하지 않는) 검토 결과를 담는 가상 문서 타입이다.
 */
@DynamoDbBean
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProjectDocument {

    private String projectId;
    private String documentType;

    /** UPLOADED / OCR_DONE / VALIDATED / GENERATED */
    private String status;

    /** AI가 필수로 판단했는지 여부 (추천 단계에서 채워짐) */
    private Boolean required;

    /** "AI" 또는 "MANUAL" - 이 서류 항목이 어떻게 목록에 들어왔는지 */
    private String source;

    /** 원본 업로드 파일의 S3 key, 예: original/invoice.pdf */
    private String s3Key;

    /** AI가 생성/수정한 파일의 S3 key, 예: generated/invoice_fixed.json */
    private String generatedS3Key;

    /** Textract 등 OCR 결과 텍스트 */
    private String ocrResult;

    /** 검증 이슈 목록 (JSON 배열 문자열) */
    private String validationResult;

    /** 이 서류가 왜 필요한지 (추천 사유) */
    private String reason;

    /** 근거 규정 */
    private String regulationReference;

    /** 생성된 문서의 버전 (수정할 때마다 증가) */
    private Integer version;

    /** DOCX 재생성 시 이전 재검토에서 입력한 값을 유지하기 위한 필드별 사용자 수정값. */
    private java.util.Map<String, String> fieldOverrides;

    /** 업로드 원본 파일명 */
    private String fileName;

    /** 업로드 파일 MIME 타입 */
    private String fileType;

    private String createdAt;
    private String updatedAt;

    @DynamoDbPartitionKey
    @DynamoDbAttribute("project_id")
    public String getProjectId() {
        return projectId;
    }

    @DynamoDbSortKey
    @DynamoDbAttribute("document_type")
    public String getDocumentType() {
        return documentType;
    }

    @DynamoDbAttribute("status")
    public String getStatus() {
        return status;
    }

    @DynamoDbAttribute("required")
    public Boolean getRequired() {
        return required;
    }

    @DynamoDbAttribute("source")
    public String getSource() {
        return source;
    }

    @DynamoDbAttribute("s3_key")
    public String getS3Key() {
        return s3Key;
    }

    @DynamoDbAttribute("generated_s3_key")
    public String getGeneratedS3Key() {
        return generatedS3Key;
    }

    @DynamoDbAttribute("ocr_result")
    public String getOcrResult() {
        return ocrResult;
    }

    @DynamoDbAttribute("validation_result")
    public String getValidationResult() {
        return validationResult;
    }

    @DynamoDbAttribute("reason")
    public String getReason() {
        return reason;
    }

    @DynamoDbAttribute("regulation_reference")
    public String getRegulationReference() {
        return regulationReference;
    }

    @DynamoDbAttribute("version")
    public Integer getVersion() {
        return version;
    }

    @DynamoDbAttribute("field_overrides")
    public java.util.Map<String, String> getFieldOverrides() {
        return fieldOverrides;
    }

    @DynamoDbAttribute("file_name")
    public String getFileName() {
        return fileName;
    }

    @DynamoDbAttribute("file_type")
    public String getFileType() {
        return fileType;
    }

    @DynamoDbAttribute("created_at")
    public String getCreatedAt() {
        return createdAt;
    }

    @DynamoDbAttribute("updated_at")
    public String getUpdatedAt() {
        return updatedAt;
    }

    /** 케이스 전체(특정 서류에 속하지 않는) 검토 결과를 담는 가상 문서 타입 키. */
    public static final String GENERAL_DOCUMENT_TYPE = "GENERAL";
}
