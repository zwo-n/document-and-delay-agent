package com.customs.ai.knowledgebase;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * {@link KnowledgeBaseCategory}의 leaf 상대 경로들로부터
 * S3에 실제로 생성해야 할 전체 Prefix 목록(중간 디렉터리 포함)을 계산한다.
 *
 * <p>예를 들어 leaf 경로 {@code "countries/japan/cosmetics/regulations"} 하나로부터
 * {@code countries/}, {@code countries/japan/}, {@code countries/japan/cosmetics/},
 * {@code countries/japan/cosmetics/regulations/} 4단계 Prefix를 모두 만들어낸다.
 * 이렇게 하면 S3 콘솔/Bedrock Knowledge Base 데이터소스 탐색기에서
 * 중간 단계 폴더도 비어있지 않고 그대로 보인다.
 */
@Component
public class KnowledgeBasePrefixResolver {

    private final String rootPrefix;

    public KnowledgeBasePrefixResolver(@Value("${aws.s3.prefix.knowledge-base}") String rootPrefix) {
        this.rootPrefix = normalizeToFolder(rootPrefix);
    }

    /** {@code knowledge-base/} 루트 Prefix (항상 "/"로 끝난다). */
    public String getRootPrefix() {
        return rootPrefix;
    }

    /**
     * 정의된 모든 {@link KnowledgeBaseCategory}로부터, 생성해야 하는 전체 S3 Prefix 목록을
     * 중복 없이, 상위 디렉터리가 하위 디렉터리보다 먼저 오는 순서로 반환한다.
     */
    public Set<String> resolveAllPrefixes() {
        Set<String> prefixes = new LinkedHashSet<>();
        for (KnowledgeBaseCategory category : KnowledgeBaseCategory.values()) {
            prefixes.addAll(resolveWithAncestors(category));
        }
        return prefixes;
    }

    /** 주어진 분류(leaf)의 전체 S3 Prefix(예: {@code "knowledge-base/countries/japan/cosmetics/regulations/"})를 반환한다. */
    public String resolveLeafPrefix(KnowledgeBaseCategory category) {
        return rootPrefix + category.getRelativePath() + "/";
    }

    /** 주어진 분류의 leaf 경로와, 그 경로의 모든 상위 디렉터리 Prefix를 함께(상위 -> 하위 순서로) 반환한다. */
    private Set<String> resolveWithAncestors(KnowledgeBaseCategory category) {
        Set<String> result = new LinkedHashSet<>();
        String[] segments = category.getRelativePath().split("/");

        StringBuilder accumulated = new StringBuilder(rootPrefix);
        for (String segment : segments) {
            accumulated.append(segment).append("/");
            result.add(accumulated.toString());
        }
        return result;
    }

    private String normalizeToFolder(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            throw new IllegalArgumentException("aws.s3.prefix.knowledge-base 설정값이 비어있습니다.");
        }
        return prefix.endsWith("/") ? prefix : prefix + "/";
    }
}
