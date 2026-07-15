package com.customs.ai.tool;

import com.customs.ai.aws.BedrockKnowledgeBaseClient;
import com.customs.ai.agent.PromptTemplate;
import com.customs.ai.provider.HskRelatedLawsProvider;
import com.customs.ai.provider.RegulationSearchProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Document Agent Tool: 규정/필요서류 검색.
 *
 * <p>국가/품목/HS Code/문서종류를 바탕으로 두 경로의 검색 결과를 합쳐서 반환한다.
 * <ol>
 *   <li>팀원이 만든 규칙 기반 검색({@link RegulationSearchProvider} 로컬 JSON,
 *       {@link HskRelatedLawsProvider} HS코드→법령→필요서류) - 결정론적이라 정확도가
 *       높은 항목(필요서류 목록, 세관장확인 대상 법령)을 우선 앞에 배치한다.</li>
 *   <li>Bedrock Knowledge Base 벡터검색 - 로컬 데이터에 없는 조문/작성규칙/템플릿 등
 *       자유형식 텍스트를 보완한다.</li>
 * </ol>
 * GenerateDocumentTool과 ValidationTool은 두 출처가 섞인 이 결과를 구분 없이
 * "근거 자료 텍스트 목록"으로만 사용하므로, 두 Provider 중 하나가 비어도(예: HS Code 미입력)
 * 나머지 결과로 정상 동작한다.
 */
@Component
public class KnowledgeSearchTool {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeSearchTool.class);
    private static final int DEFAULT_MAX_RESULTS = 5;

    private final BedrockKnowledgeBaseClient kbClient;
    private final RegulationSearchProvider regulationSearchProvider;
    private final HskRelatedLawsProvider hskRelatedLawsProvider;

    public KnowledgeSearchTool(BedrockKnowledgeBaseClient kbClient,
                                RegulationSearchProvider regulationSearchProvider,
                                HskRelatedLawsProvider hskRelatedLawsProvider) {
        this.kbClient = kbClient;
        this.regulationSearchProvider = regulationSearchProvider;
        this.hskRelatedLawsProvider = hskRelatedLawsProvider;
    }

    /** 문서 생성을 위한 근거 자료(규정/템플릿/필수항목)를 검색한다. exportCountry가 없으면(예: "한국" 고정 프로젝트가 아닌 경우) 규칙 기반 검색은 건너뛰고 KB 검색만 사용한다. */
    public List<String> searchForGeneration(String exportCountry, String country, String item, String hsCode, String documentType) {
        List<String> results = new ArrayList<>(searchRuleBasedRequiredDocuments(exportCountry, country, item, hsCode));
        String query = PromptTemplate.knowledgeSearchQueryForGeneration(country, item, hsCode, documentType);
        log.info("[KnowledgeSearchTool] 문서 생성용 KB 검색 실행: {}", query);
        results.addAll(kbClient.retrieve(query, DEFAULT_MAX_RESULTS));
        return results;
    }

    /** 하위 호환용 오버로드: exportCountry를 모를 때는 기본값("한국")으로 규칙 기반 검색을 시도한다. */
    public List<String> searchForGeneration(String country, String item, String hsCode, String documentType) {
        return searchForGeneration("한국", country, item, hsCode, documentType);
    }

    /** 문서 검증을 위한 근거 자료(제출조건/라벨/인증서/금지성분/원산지 요건)를 검색한다. */
    public List<String> searchForValidation(String exportCountry, String country, String item, String hsCode, String documentType) {
        List<String> results = new ArrayList<>(searchRuleBasedRequiredDocuments(exportCountry, country, item, hsCode));
        results.addAll(searchRuleBasedRegulations(exportCountry, hsCode));
        String query = PromptTemplate.knowledgeSearchQueryForValidation(country, item, hsCode, documentType);
        log.info("[KnowledgeSearchTool] 문서 검증용 KB 검색 실행: {}", query);
        results.addAll(kbClient.retrieve(query, DEFAULT_MAX_RESULTS));
        return results;
    }

    /** 하위 호환용 오버로드. */
    public List<String> searchForValidation(String country, String item, String hsCode, String documentType) {
        return searchForValidation("한국", country, item, hsCode, documentType);
    }

    /** 임의의 자유 질의로 Knowledge Base를 검색한다 (Agent가 단순 규정 문의를 처리할 때 사용). */
    public List<String> search(String freeformQuery) {
        log.info("[KnowledgeSearchTool] 자유 질의 검색 실행: {}", freeformQuery);
        return kbClient.retrieve(freeformQuery, DEFAULT_MAX_RESULTS);
    }

    public boolean isKnowledgeBaseAvailable() {
        return kbClient.isAvailable();
    }

    /** RegulationSearchProvider(로컬 JSON 규칙)로 필요 서류 목록을 조회해 텍스트로 변환한다. */
    private List<String> searchRuleBasedRequiredDocuments(String exportCountry, String importCountry, String item, String hsCode) {
        try {
            List<Map<String, Object>> required = regulationSearchProvider.getRequiredDocuments(
                    exportCountry, importCountry, item, hsCode != null ? hsCode : "");
            List<String> texts = new ArrayList<>();
            for (Map<String, Object> doc : required) {
                texts.add(String.format("[필요서류] %s (필수여부: %s) - %s",
                        doc.getOrDefault("document_type", ""),
                        doc.getOrDefault("required", true),
                        doc.getOrDefault("reason", "")));
            }
            if (!texts.isEmpty()) {
                log.info("[KnowledgeSearchTool] 규칙 기반 필요서류 {}건 조회 (exportCountry={}, importCountry={}, item={})",
                        texts.size(), exportCountry, importCountry, item);
            }
            return texts;
        } catch (Exception e) {
            log.warn("[KnowledgeSearchTool] 규칙 기반 필요서류 조회 실패, KB 검색만 사용합니다: {}", e.getMessage());
            return List.of();
        }
    }

    /** HskRelatedLawsProvider(HS코드→법령)로 세관장확인 대상 여부와 관련 법령을 텍스트로 변환한다. */
    private List<String> searchRuleBasedRegulations(String exportCountry, String hsCode) {
        if (hsCode == null || hsCode.isBlank()) return List.of();
        try {
            boolean isImport = !isKorea(exportCountry);
            List<HskRelatedLawsProvider.RequiredDocumentResult> results =
                    hskRelatedLawsProvider.getRequiredDocuments(hsCode, isImport);
            List<String> texts = new ArrayList<>();
            for (HskRelatedLawsProvider.RequiredDocumentResult r : results) {
                texts.add(String.format("[세관장확인 법령] %s (담당기관: %s) - 필요서류: %s",
                        r.lawName(), r.authority(), String.join(", ", r.requiredDocuments())));
            }
            if (!texts.isEmpty()) {
                log.info("[KnowledgeSearchTool] HS Code {} 세관장확인 법령 {}건 조회", hsCode, texts.size());
            }
            return texts;
        } catch (Exception e) {
            log.warn("[KnowledgeSearchTool] HS Code 기반 법령 조회 실패: {}", e.getMessage());
            return List.of();
        }
    }

    private boolean isKorea(String country) {
        if (country == null) return true;
        String lower = country.toLowerCase().trim();
        return lower.equals("korea") || lower.equals("한국") || lower.equals("kr")
                || lower.equals("south korea") || lower.equals("대한민국");
    }
}
