package com.customs.ai.knowledgebase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * S3 버킷 내부에 Amazon Bedrock Knowledge Base용 가상 폴더(Prefix) 구조를 생성하는 서비스.
 *
 * <p>S3에는 실제 디렉터리가 없으므로, key가 {@code "/"}로 끝나고 본문이 0바이트인
 * 플레이스홀더 객체를 생성해 가상 폴더를 표현한다. 이미 존재하는 Prefix는
 * 재생성하지 않는다({@link #existsInS3(String)}로 사전 확인 후 스킵).
 *
 * <p>생성해야 할 폴더 구조 자체는 {@link KnowledgeBaseCategory}에 정의되어 있으며,
 * 이 서비스는 그 정의를 읽어 실제 S3 API를 호출하는 역할만 담당한다.
 */
@Service
public class KnowledgeBasePrefixService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBasePrefixService.class);

    private final S3Client s3Client;
    private final KnowledgeBasePrefixResolver prefixResolver;
    private final String bucket;

    public KnowledgeBasePrefixService(S3Client s3Client,
                                       KnowledgeBasePrefixResolver prefixResolver,
                                       @Value("${aws.s3.bucket}") String bucket) {
        this.s3Client = s3Client;
        this.prefixResolver = prefixResolver;
        this.bucket = bucket;
    }

    /**
     * {@link KnowledgeBaseCategory}에 정의된 전체 Knowledge Base 폴더 구조를 S3에 생성한다.
     * 이미 존재하는 Prefix는 건너뛴다.
     *
     * @return 이번 호출로 새로 생성된 Prefix 목록 (생성 순서: 상위 -> 하위)
     */
    public List<String> ensureKnowledgeBaseStructure() {
        Set<String> allPrefixes = prefixResolver.resolveAllPrefixes();
        List<String> created = new ArrayList<>();
        List<String> alreadyExisted = new ArrayList<>();

        for (String prefix : allPrefixes) {
            if (existsInS3(prefix)) {
                alreadyExisted.add(prefix);
                continue;
            }
            createFolderPlaceholder(prefix);
            created.add(prefix);
        }

        log.info("Knowledge Base Prefix 초기화 완료 - 버킷: {}, 신규 생성: {}건, 기존 유지: {}건",
                bucket, created.size(), alreadyExisted.size());
        logAllPrefixes(allPrefixes);

        return created;
    }

    /** 지정한 key가 S3에 이미 존재하는지 확인한다. */
    private boolean existsInS3(String key) {
        try {
            s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        }
    }

    /** key가 "/"로 끝나는 0바이트 객체를 생성해 가상 폴더를 표현한다. */
    private void createFolderPlaceholder(String key) {
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .build(),
                RequestBody.empty());
        log.debug("Prefix 생성: s3://{}/{}", bucket, key);
    }

    /** 생성 완료 후 전체 Prefix 목록을 정렬해서 로그로 출력한다. */
    private void logAllPrefixes(Set<String> allPrefixes) {
        Set<String> sorted = new TreeSet<>(allPrefixes);
        log.info("=== Knowledge Base Prefix 목록 (총 {}건) ===", sorted.size());
        for (String prefix : sorted) {
            log.info(" - s3://{}/{}", bucket, prefix);
        }
        log.info("=== Knowledge Base Prefix 목록 끝 ===");
    }
}
