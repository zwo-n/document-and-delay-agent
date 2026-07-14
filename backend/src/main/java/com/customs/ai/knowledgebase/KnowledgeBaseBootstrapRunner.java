package com.customs.ai.knowledgebase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 애플리케이션 기동 시 단 한 번, Amazon Bedrock Knowledge Base용 S3 Prefix 구조가
 * 존재하는지 확인하고 없는 부분만 생성한다.
 *
 * <p>{@link ApplicationRunner}는 Spring 컨텍스트가 완전히 초기화된 직후,
 * 서버가 요청을 받기 시작하기 전에 정확히 한 번 실행된다.
 * 이미 존재하는 Prefix는 재생성하지 않으므로, 재시작을 반복해도 안전하다(idempotent).
 */
@Component
@Order(1)
public class KnowledgeBaseBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseBootstrapRunner.class);

    private final KnowledgeBasePrefixService prefixService;

    public KnowledgeBaseBootstrapRunner(KnowledgeBasePrefixService prefixService) {
        this.prefixService = prefixService;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("Knowledge Base S3 Prefix 구조 초기화를 시작합니다...");
        try {
            prefixService.ensureKnowledgeBaseStructure();
        } catch (Exception e) {
            // Prefix 초기화 실패가 애플리케이션 기동 자체를 막지 않도록 한다.
            // (예: 일시적 네트워크 오류, 권한 문제 등) - 서버는 계속 뜨고 원인은 로그로 남긴다.
            log.error("Knowledge Base S3 Prefix 구조 초기화에 실패했습니다. " +
                    "S3 버킷 접근 권한 및 aws.s3.bucket 설정을 확인하세요.", e);
        }
    }
}
