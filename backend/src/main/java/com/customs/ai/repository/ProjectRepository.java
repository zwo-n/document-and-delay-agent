package com.customs.ai.repository;

import com.customs.ai.model.Project;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbIndex;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.core.pagination.sync.SdkIterable;
import software.amazon.awssdk.enhanced.dynamodb.model.Page;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * DynamoDB 테이블 Projects 접근 레포지토리.
 * PK: project_id. GSI "country-item-createdAt-index": country_item (PK) + created_at (SK).
 * (실제 AWS에 생성된 GSI 이름 기준. Project.java의 @DynamoDbSecondaryPartitionKey/
 * @DynamoDbSecondarySortKey indexNames도 동일한 이름으로 맞춰야 한다.)
 */
@Repository
public class ProjectRepository {

    private static final String COUNTRY_ITEM_INDEX = "country-item-createdAt-index";

    private final DynamoDbTable<Project> table;
    private final DynamoDbIndex<Project> countryItemIndex;

    public ProjectRepository(DynamoDbEnhancedClient enhancedClient,
                              @Value("${aws.dynamodb.table.projects}") String tableName) {
        this.table = enhancedClient.table(tableName, TableSchema.fromBean(Project.class));
        this.countryItemIndex = table.index(COUNTRY_ITEM_INDEX);
    }

    public Project save(Project project) {
        table.putItem(project);
        return project;
    }

    public Optional<Project> findById(String projectId) {
        Project item = table.getItem(Key.builder().partitionValue(projectId).build());
        return Optional.ofNullable(item);
    }

    public void deleteById(String projectId) {
        table.deleteItem(Key.builder().partitionValue(projectId).build());
    }

    /** 전체 프로젝트 목록 (생성일 최신순). 항목 수가 많아지면 GSI 기반 조회로 대체 권장. */
    public List<Project> findAllOrderByCreatedAtDesc() {
        List<Project> all = new ArrayList<>();
        table.scan().items().forEach(all::add);
        all.sort((a, b) -> {
            String ca = a.getCreatedAt() != null ? a.getCreatedAt() : "";
            String cb = b.getCreatedAt() != null ? b.getCreatedAt() : "";
            return cb.compareTo(ca);
        });
        return all;
    }

    /**
     * country_item GSI로 특정 국가+품목의 과거 프로젝트를 조회한다.
     * 위험도 예측(과거 유사 건 검색), 템플릿 재사용에 사용.
     */
    public List<Project> findByCountryItem(String country, String item) {
        String countryItem = country + "#" + item;
        QueryConditional condition = QueryConditional.keyEqualTo(
                Key.builder().partitionValue(countryItem).build());

        SdkIterable<Page<Project>> pages = countryItemIndex.query(r -> r.queryConditional(condition));
        List<Project> results = new ArrayList<>();
        pages.forEach(page -> results.addAll(page.items()));
        return results;
    }

    /** customs_cleared 상태이며 country_item이 일치하는 프로젝트(템플릿 재사용 후보)만 필터링해 반환한다. */
    public List<Project> searchTemplates(String importCountry, String hsCodePrefix, String itemName) {
        List<Project> candidates;
        if (importCountry != null && itemName != null) {
            candidates = findByCountryItem(importCountry, itemName);
        } else {
            candidates = findAllOrderByCreatedAtDesc();
        }
        return candidates.stream()
                .filter(p -> "customs_cleared".equals(p.getStatus()))
                .filter(p -> importCountry == null || importCountry.equals(p.getCountry()))
                .filter(p -> hsCodePrefix == null || (p.getHsCode() != null && p.getHsCode().startsWith(hsCodePrefix)))
                .filter(p -> itemName == null || (p.getItem() != null && p.getItem().contains(itemName)))
                .sorted((a, b) -> {
                    String ca = a.getCreatedAt() != null ? a.getCreatedAt() : "";
                    String cb = b.getCreatedAt() != null ? b.getCreatedAt() : "";
                    return cb.compareTo(ca);
                })
                .limit(10)
                .collect(Collectors.toList());
    }

    /** 특정 국가/HS Code 접두사로 보완요청(hasCorrectionRequest=true) 이력이 있는 과거 프로젝트를 조회한다. */
    public List<Project> findPastCorrectionsByCountryAndHsPrefix(String importCountry, String hsPrefix) {
        List<Project> all = findAllOrderByCreatedAtDesc();
        return all.stream()
                .filter(p -> Boolean.TRUE.equals(p.getHasCorrectionRequest()))
                .filter(p -> importCountry == null || importCountry.equals(p.getCountry()))
                .filter(p -> hsPrefix == null || hsPrefix.isEmpty()
                        || (p.getHsCode() != null && p.getHsCode().startsWith(hsPrefix)))
                .collect(Collectors.toList());
    }
}
