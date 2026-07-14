package com.customs.ai.tool;

import com.customs.ai.aws.BedrockKnowledgeBaseClient;
import com.customs.ai.agent.PromptTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Document Agent Tool: Knowledge Base 검색.
 *
 * <p>국가/품목/HS Code/문서종류를 바탕으로 Bedrock Knowledge Base에서
 * (1) 필요한 제출 서류, (2) 국가 규정, (3) 작성 규칙, (4) 서류 템플릿,
 * (5) 필수 입력 항목을 검색해온다. 검색된 텍스트 조각들은
 * GenerateDocumentTool과 ValidationTool의 근거 자료로 그대로 전달된다.
 */
@Component
public class KnowledgeSearchTool {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeSearchTool.class);
    private static final int DEFAULT_MAX_RESULTS = 5;

    private final BedrockKnowledgeBaseClient kbClient;

    public KnowledgeSearchTool(BedrockKnowledgeBaseClient kbClient) {
        this.kbClient = kbClient;
    }

    /** 문서 생성을 위한 근거 자료(규정/템플릿/필수항목)를 검색한다. */
    public List<String> searchForGeneration(String country, String item, String hsCode, String documentType) {
        String query = PromptTemplate.knowledgeSearchQueryForGeneration(country, item, hsCode, documentType);
        log.info("[KnowledgeSearchTool] 문서 생성용 검색 실행: {}", query);
        return kbClient.retrieve(query, DEFAULT_MAX_RESULTS);
    }

    /** 문서 검증을 위한 근거 자료(제출조건/라벨/인증서/금지성분/원산지 요건)를 검색한다. */
    public List<String> searchForValidation(String country, String item, String hsCode, String documentType) {
        String query = PromptTemplate.knowledgeSearchQueryForValidation(country, item, hsCode, documentType);
        log.info("[KnowledgeSearchTool] 문서 검증용 검색 실행: {}", query);
        return kbClient.retrieve(query, DEFAULT_MAX_RESULTS);
    }

    /** 임의의 자유 질의로 Knowledge Base를 검색한다 (Agent가 단순 규정 문의를 처리할 때 사용). */
    public List<String> search(String freeformQuery) {
        log.info("[KnowledgeSearchTool] 자유 질의 검색 실행: {}", freeformQuery);
        return kbClient.retrieve(freeformQuery, DEFAULT_MAX_RESULTS);
    }

    public boolean isKnowledgeBaseAvailable() {
        return kbClient.isAvailable();
    }
}
