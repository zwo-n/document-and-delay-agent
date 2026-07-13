package com.customs.ai.repository;

import com.customs.ai.model.ProjectDocument;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * DynamoDB 테이블 Documents 접근 레포지토리.
 * PK: project_id, SK: document_type.
 * 기존 JPA의 RequiredDocument/GeneratedDocument/UploadedDocument/ValidationIssue를
 * 문서 종류 하나의 row로 통합해 다룬다.
 */
@Repository
public class DocumentRepository {

    private final DynamoDbTable<ProjectDocument> table;

    public DocumentRepository(DynamoDbEnhancedClient enhancedClient,
                               @Value("${aws.dynamodb.table.documents}") String tableName) {
        this.table = enhancedClient.table(tableName, TableSchema.fromBean(ProjectDocument.class));
    }

    public ProjectDocument save(ProjectDocument doc) {
        table.putItem(doc);
        return doc;
    }

    public Optional<ProjectDocument> findByProjectIdAndDocumentType(String projectId, String documentType) {
        ProjectDocument item = table.getItem(Key.builder()
                .partitionValue(projectId)
                .sortValue(documentType)
                .build());
        return Optional.ofNullable(item);
    }

    /** 프로젝트에 속한 모든 서류 항목(GENERAL 포함)을 조회한다. */
    public List<ProjectDocument> findByProjectId(String projectId) {
        QueryConditional condition = QueryConditional.keyEqualTo(
                Key.builder().partitionValue(projectId).build());
        List<ProjectDocument> results = new ArrayList<>();
        table.query(r -> r.queryConditional(condition)).items().forEach(results::add);
        return results;
    }

    public void deleteByProjectIdAndDocumentType(String projectId, String documentType) {
        table.deleteItem(Key.builder().partitionValue(projectId).sortValue(documentType).build());
    }

    /** 프로젝트의 모든 서류 항목을 삭제한다 (재추천 시 AI 추천분만 지울 때는 source 필터링 후 개별 삭제 사용). */
    public void deleteAllByProjectId(String projectId) {
        for (ProjectDocument doc : findByProjectId(projectId)) {
            deleteByProjectIdAndDocumentType(projectId, doc.getDocumentType());
        }
    }
}
