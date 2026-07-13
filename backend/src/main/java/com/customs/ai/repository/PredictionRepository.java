package com.customs.ai.repository;

import com.customs.ai.model.Prediction;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.util.Optional;

/**
 * DynamoDB 테이블 Predictions 접근 레포지토리.
 * PK: project_id. 프로젝트당 최신 예측 결과 1건을 덮어쓰기로 저장한다.
 */
@Repository
public class PredictionRepository {

    private final DynamoDbTable<Prediction> table;

    public PredictionRepository(DynamoDbEnhancedClient enhancedClient,
                                 @Value("${aws.dynamodb.table.predictions}") String tableName) {
        this.table = enhancedClient.table(tableName, TableSchema.fromBean(Prediction.class));
    }

    public Prediction save(Prediction prediction) {
        table.putItem(prediction);
        return prediction;
    }

    public Optional<Prediction> findByProjectId(String projectId) {
        Prediction item = table.getItem(Key.builder().partitionValue(projectId).build());
        return Optional.ofNullable(item);
    }
}
