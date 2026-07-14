package com.customs.ai.knowledgebase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Bedrock Knowledge Base 문서(PDF 등)를 {@link KnowledgeBaseCategory}에 정의된
 * 올바른 S3 Prefix 아래에만 업로드하도록 강제하는 서비스.
 *
 * <p>업로드 대상 폴더를 문자열이 아닌 {@link KnowledgeBaseCategory} enum으로만 받기 때문에,
 * 존재하지 않거나 오타가 있는 경로로 문서가 잘못 올라가는 것을 컴파일 시점에 방지한다.
 * 새로운 국가/품목이 추가되어 {@link KnowledgeBaseCategory}에 값이 늘어나면
 * 이 서비스는 별도 수정 없이 그대로 새 분류에 대한 업로드를 지원한다.
 */
@Service
public class KnowledgeBaseUploadService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseUploadService.class);

    private final S3Client s3Client;
    private final KnowledgeBasePrefixResolver prefixResolver;
    private final String bucket;

    public KnowledgeBaseUploadService(S3Client s3Client,
                                       KnowledgeBasePrefixResolver prefixResolver,
                                       @Value("${aws.s3.bucket}") String bucket) {
        this.s3Client = s3Client;
        this.prefixResolver = prefixResolver;
        this.bucket = bucket;
    }

    /**
     * 지정한 분류 폴더 아래에 문서(PDF 등)를 업로드한다.
     *
     * @param category    업로드 대상 분류 (예: {@link KnowledgeBaseCategory#JAPAN_COSMETICS_REGULATIONS})
     * @param fileName    저장할 파일명 (예: {@code "pmda_cosmetics_regulations.pdf"})
     * @param content     파일 바이트
     * @param contentType MIME 타입 (예: {@code "application/pdf"}), null이면 미지정
     * @return 생성된 전체 S3 key (예: {@code "knowledge-base/countries/japan/cosmetics/regulations/pmda_cosmetics_regulations.pdf"})
     */
    public String upload(KnowledgeBaseCategory category, String fileName, byte[] content, String contentType) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("fileName은 비어있을 수 없습니다.");
        }

        String key = prefixResolver.resolveLeafPrefix(category) + fileName;

        PutObjectRequest.Builder requestBuilder = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key);
        if (contentType != null && !contentType.isBlank()) {
            requestBuilder.contentType(contentType);
        }

        s3Client.putObject(requestBuilder.build(), RequestBody.fromBytes(content));
        log.info("Knowledge Base 문서 업로드 완료: s3://{}/{}", bucket, key);
        return key;
    }

    /** 편의 메서드: Content-Type을 {@code "application/pdf"}로 고정해 PDF를 업로드한다. */
    public String uploadPdf(KnowledgeBaseCategory category, String fileName, byte[] content) {
        return upload(category, fileName, content, "application/pdf");
    }
}
