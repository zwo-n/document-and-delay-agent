package com.customs.ai.dto.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/** GenerateDocumentTool의 생성 결과. JSON과 Markdown 두 형식을 모두 담는다. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GeneratedDocumentDto {

    private String documentType;

    /** 구조화된 JSON (Map 형태, 그대로 직렬화됨) */
    private Map<String, Object> json;

    /** 사람이 읽기 좋은 Markdown 표현 */
    private String markdown;

    /** DynamoDB에 저장된 문서 식별 정보 (project_id + document_type) */
    private String projectId;

    /** S3에 저장된 위치 (key). LLM 생성(JSON/Markdown 텍스트) 시에는 이 필드만 채워진다. */
    private String s3Key;

    /**
     * Python(python-docx) 문서 생성기로 만든 .docx 원본의 S3 key.
     * generated/docx/ prefix 아래 저장되며, LLM 생성 경로에서는 null이다.
     */
    private String docxS3Key;

    /**
     * docxS3Key를 LibreOffice로 변환한 .pdf의 S3 key.
     * generated/pdf/ prefix 아래 저장되며, 변환이 불가능한 환경(LibreOffice 미설치)이나
     * LLM 생성 경로에서는 null이다.
     */
    private String pdfS3Key;

    private Integer version;
}
