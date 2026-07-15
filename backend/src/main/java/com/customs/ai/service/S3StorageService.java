package com.customs.ai.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;

/**
 * S3 버킷 접근 서비스.
 * 버킷 폴더 구조: knowledge-base/ (Bedrock KB 데이터소스, 읽기 전용 참고),
 * original/ (사용자 업로드 원본), generated/ (AI 생성/수정 문서), report/ (최종 보고서).
 */
@Service
public class S3StorageService {

    private final S3Client s3Client;
    private final String bucket;
    private final String originalPrefix;
    private final String generatedPrefix;
    private final String reportPrefix;

    public S3StorageService(
            S3Client s3Client,
            @Value("${aws.s3.bucket}") String bucket,
            @Value("${aws.s3.prefix.original}") String originalPrefix,
            @Value("${aws.s3.prefix.generated}") String generatedPrefix,
            @Value("${aws.s3.prefix.report}") String reportPrefix) {
        this.s3Client = s3Client;
        this.bucket = bucket;
        this.originalPrefix = originalPrefix;
        this.generatedPrefix = generatedPrefix;
        this.reportPrefix = reportPrefix;
    }

    /** original/ 폴더에 사용자 업로드 원본 파일을 저장하고 S3 key를 반환한다. */
    public String uploadOriginal(String fileName, byte[] content, String contentType) {
        String key = originalPrefix + fileName;
        putObject(key, content, contentType);
        return key;
    }

    /** generated/ 폴더에 AI 생성/수정 문서를 저장하고 S3 key를 반환한다. */
    public String uploadGenerated(String fileName, byte[] content, String contentType) {
        String key = generatedPrefix + fileName;
        putObject(key, content, contentType);
        return key;
    }

    /**
     * generated/docx/ 폴더에 Python(python-docx) 문서 생성기가 만든 .docx 원본을 저장한다.
     * LLM이 만든 JSON/Markdown 텍스트(uploadGenerated)와 파일 종류를 prefix로 구분해,
     * DynamoDB 스키마 변경 없이 "이 문서가 텍스트인지 docx인지"를 S3 key 경로로 알 수 있게 한다.
     */
    public String uploadGeneratedDocx(String fileName, byte[] content) {
        String key = generatedPrefix + "docx/" + fileName;
        putObject(key, content, "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        return key;
    }

    /** generated/pdf/ 폴더에 docx를 LibreOffice로 변환한 .pdf를 저장한다. */
    public String uploadGeneratedPdf(String fileName, byte[] content) {
        String key = generatedPrefix + "pdf/" + fileName;
        putObject(key, content, "application/pdf");
        return key;
    }

    /** report/ 폴더에 최종 검토 보고서를 저장하고 S3 key를 반환한다. */
    public String uploadReport(String fileName, byte[] content, String contentType) {
        String key = reportPrefix + fileName;
        putObject(key, content, contentType);
        return key;
    }

    private void putObject(String key, byte[] content, String contentType) {
        PutObjectRequest.Builder builder = PutObjectRequest.builder()
                .bucket(bucket)
                .key(key);
        if (contentType != null && !contentType.isEmpty()) {
            builder.contentType(contentType);
        }
        s3Client.putObject(builder.build(), RequestBody.fromBytes(content));
    }

    /** 주어진 S3 key의 객체를 바이트 배열로 읽어온다. */
    public byte[] download(String key) {
        try (ResponseInputStream<GetObjectResponse> is = s3Client.getObject(
                GetObjectRequest.builder().bucket(bucket).key(key).build())) {
            return is.readAllBytes();
        } catch (IOException e) {
            throw new RuntimeException("S3 객체를 읽는 중 오류가 발생했습니다: " + key, e);
        }
    }

    /** 주어진 S3 key의 객체를 InputStream으로 반환한다 (대용량/스트리밍용). */
    public InputStream downloadStream(String key) {
        return s3Client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
    }

    public void delete(String key) {
        s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    public String getBucket() {
        return bucket;
    }
}
