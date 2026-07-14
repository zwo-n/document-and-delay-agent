package com.customs.ai.extract.cli;

import com.customs.ai.extract.config.EnvConfig;
import com.customs.ai.extract.core.DocumentExtractor;
import com.customs.ai.extract.core.ExtractionResult;
import com.customs.ai.extract.core.JsonSupport;
import com.customs.ai.extract.schema.Schemas;
import com.customs.ai.extract.validate.ExtractionValidator;
import com.customs.ai.extract.validate.ValidationResult;
import com.fasterxml.jackson.databind.ObjectWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * "테스트_검증용 문서/" 폴더의 PDF 9종을 순회하며 Bedrock(또는 Mock)으로 정보를 추출하고,
 * 결과를 output/{문서타입}.json 으로 저장하는 배치 테스트.
 *
 * <p>Python bedrock/batch_test.py에 대응한다.
 *
 * <p>실행: {@code ./gradlew run -PmainClass=com.customs.ai.extract.cli.BatchTest}
 *
 * <p>Mock 모드 여부는 DocumentExtractor와 동일하게 환경변수 USE_MOCK 으로 제어된다.
 * (.env 파일 또는 export USE_MOCK=false 로 설정, 기본값은 true)
 */
public final class BatchTest {

    private BatchTest() {
    }

    public static void main(String[] args) throws IOException {
        Path outputDir = ProjectPaths.outputDir();
        Files.createDirectories(outputDir);

        String modeLabel = EnvConfig.isMockMode() ? "MOCK" : "REAL";
        log("=== Bedrock 배치 테스트 시작 (모드: " + modeLabel + ") ===");
        log("대상 폴더: " + ProjectPaths.testDocsDir());

        int successCount = 0;
        int failCount = 0;
        int total = Schemas.FILENAME_TO_DOC_TYPE.size();

        ObjectWriter writer = JsonSupport.MAPPER.writerWithDefaultPrettyPrinter();

        for (Map.Entry<String, String> entry : Schemas.FILENAME_TO_DOC_TYPE.entrySet()) {
            String filename = entry.getKey();
            String docType = entry.getValue();
            Path pdfPath = ProjectPaths.testDocsDir().resolve(filename);

            long start = System.currentTimeMillis();

            if (!Files.isRegularFile(pdfPath)) {
                double elapsed = (System.currentTimeMillis() - start) / 1000.0;
                log(String.format("[SKIP] %s -> 파일 없음 (%.2fs)", filename, elapsed));
                failCount++;
                continue;
            }

            ExtractionResult result = DocumentExtractor.extractDocument(pdfPath.toString(), docType);
            double elapsed = (System.currentTimeMillis() - start) / 1000.0;

            if (result.isSuccess()) {
                successCount++;
                ValidationResult validation = ExtractionValidator.validateExtraction(docType, result.getData());
                Path outputPath = outputDir.resolve(docType + ".json");
                writer.writeValue(outputPath.toFile(), result.getData());

                String status = validation.isValid() ? "OK" : "OK(필수필드 누락)";
                log(String.format("[%s] %s -> %s (%.2fs, mock=%s)",
                        status, filename, outputPath, elapsed, result.isMock()));
                if (!validation.isValid()) {
                    log("         누락 필드: " + validation.getMissingFields());
                }
            } else {
                failCount++;
                log(String.format("[FAIL] %s -> %s (%.2fs)", filename, result.getError(), elapsed));
            }
        }

        log("=== 배치 테스트 완료 ===");
        log(String.format("성공: %d / 실패: %d / 전체: %d", successCount, failCount, total));
    }

    private static void log(String message) {
        System.out.println(message);
    }
}
