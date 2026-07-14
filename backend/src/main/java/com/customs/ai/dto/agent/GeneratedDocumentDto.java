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

    /** S3에 저장된 위치 (key) */
    private String s3Key;

    private Integer version;
}
