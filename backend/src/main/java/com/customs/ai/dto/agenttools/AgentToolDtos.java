package com.customs.ai.dto.agenttools;

import com.customs.ai.dto.agent.CrossValidationDto;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Action Group adapter({@code /api/agent-tools/**}) 전용 요청/응답 DTO 모음.
 *
 * <p>Bedrock Agent는 Java Spring Bean(Tool 클래스)을 직접 호출할 수 없고, Action Group으로
 * 등록된 REST API(OpenAPI schema 기반)만 호출할 수 있다. 이 DTO들은 그 REST 경계에서만
 * 쓰이는 얇은 래퍼로, 실제 로직은 전부 기존 Tool 클래스(KnowledgeSearchTool, OCRTool,
 * ValidationTool, ConsistencyValidationTool, GenerateDocumentTool,
 * PythonDocumentGeneratorTool, StorageTool)에 위임한다.
 *
 * <p>파일 바이트를 직접 주고받지 않고 S3 key로만 참조한다 (요구사항: "파일 처리는 S3 key
 * 기반으로 할 것"). Agent가 파일 내용 자체를 프롬프트에 담을 필요가 없어 토큰 낭비도 없다.
 */
public final class AgentToolDtos {

    private AgentToolDtos() {}

    // ---------------- load_project_context ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoadProjectContextRequest {
        private String projectId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoadProjectContextResponse {
        private String projectId;
        private String title;
        private String exportCountry;
        private String importCountry;
        private String itemName;
        private String hsCode;
        private Integer quantity;
        private Double totalPrice;
        private String currency;
        private String originCountry;
        /** 현재 등록된 문서 종류 -> 상태(UPLOADED/OCR_DONE/GENERATED/VALIDATED 등) */
        private Map<String, String> documents;
        /** Agent가 OCR 액션의 필수 인자를 추측하지 않고 그대로 사용할 수 있는 문서 메타데이터. */
        private List<DocumentInfo> documentFiles;

        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class DocumentInfo {
            private String documentType;
            private String status;
            private String source;
            private String s3Key;
            private String fileName;
            private String contentType;
            private boolean needsOcr;
        }
    }

    // ---------------- search_required_documents ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SearchRequiredDocumentsRequest {
        private String projectId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SearchRequiredDocumentsResponse {
        private List<RequiredDocument> requiredDocuments;
        private List<String> alreadyProvidedDocumentTypes;
        private List<String> missingRequiredDocumentTypes;

        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class RequiredDocument {
            private String documentType;
            private boolean required;
            private String reason;
        }
    }

    // ---------------- ocr_document ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OcrDocumentRequest {
        private String projectId;
        private String documentType;
        /** S3 key (original/ 하위). 파일 바이트는 이미 Step1 업로드 시점에 S3에 있다고 가정한다. */
        private String s3Key;
        private String fileName;
        private String contentType;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OcrDocumentResponse {
        private String documentType;
        private boolean usedOcr;
        private String documentKind;
        /** 추출된 텍스트 (Agent 프롬프트에 그대로 노출될 수 있으므로 너무 길면 앞부분만 반환) */
        private String extractedTextPreview;
        private int extractedTextLength;
    }

    // ---------------- generate_missing_document ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GenerateMissingDocumentRequest {
        private String projectId;
        private String documentType;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GenerateMissingDocumentResponse {
        private String documentType;
        private boolean generatedViaPython;
        private String generatedS3Key;
        private boolean pdfAvailable;
        /** Python 생성기가 채우지 못해 사용자 직접 입력이 필요한 필드 목록 (있으면 Agent가 required issue로 보고해야 함) */
        private List<ValidationIssueDto> requiredFieldIssues;
    }

    // ---------------- validate_project ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ValidateProjectRequest {
        private String projectId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ValidateProjectResponse {
        private List<ValidationIssueDto> issues;
        private int highSeverityCount;
    }

    // ---------------- validate_document ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ValidateDocumentRequest {
        private String projectId;
        private String documentType;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ValidateDocumentResponse {
        private String documentType;
        private List<ValidationIssueDto> issues;
        private boolean savedToStorage;
    }

    // ---------------- compare_documents ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompareDocumentsRequest {
        private String projectId;
        /** 비워두면 프로젝트의 모든 생성/업로드 문서를 대상으로 한다. */
        private List<String> documentTypes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompareDocumentsResponse {
        private CrossValidationDto crossValidation;
    }

    // ---------------- save_validation_result ----------------

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SaveValidationResultRequest {
        private String projectId;
        private String documentType;
        private List<ValidationIssueDto> issues;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SaveValidationResultResponse {
        private boolean saved;
        private int issueCount;
    }

    // ---------------- 공통 오류 응답 ----------------

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ErrorResponse {
        private String error;
        private String message;
    }
}
