package com.customs.ai.extract.cli;

import com.customs.ai.extract.core.DocumentExtractor;
import com.customs.ai.extract.core.ExtractionResult;
import com.customs.ai.extract.core.JsonSupport;
import com.fasterxml.jackson.databind.ObjectWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * "테스트_검증용 문서/" 폴더의 견본 서식 PDF 9종에서 "필드 구조(템플릿)"를 추출하는 배치 스크립트.
 *
 * <p>Python bedrock/extract_templates.py에 대응한다. BatchTest(값 추출, output/*.json)와는
 * 완전히 별도의 파이프라인이다. DocumentExtractor.extractTemplateStructure()를 사용해
 * "이 문서를 작성하려면 어떤 항목을 채워야 하는지"를 추출하고,
 * templates/{영문키}_template.json 으로 저장한다.
 *
 * <p>이 결과는 schemas.py(Schemas.java)의 DOCUMENT_SCHEMAS를 정교하게 채우기 위한 초안(draft)이며,
 * 사람이 검토한 뒤 수동으로 반영하는 용도로만 쓰인다.
 *
 * <p>실제 Amazon Bedrock Converse API를 호출하므로 AWS 자격증명/권한이 필요하다
 * (Mock 모드는 지원하지 않는다).
 *
 * <p>실행: {@code ./gradlew run -PmainClass=com.customs.ai.extract.cli.ExtractTemplates}
 */
public final class ExtractTemplates {

    private ExtractTemplates() {
    }

    /**
     * 파일명 -&gt; (한글 라벨, 영문 키) 매핑.
     *
     * <p>영문 키는 결과 저장 파일명({영문키}_template.json)과 Bedrock document.name
     * (하이픈으로 치환)에 사용된다. 이 매핑은 이 CLI 전용이며 schemas.py의
     * FILENAME_TO_DOC_TYPE과는 독립적으로 관리한다 (값 추출 파이프라인과 완전히 분리하기 위함).
     */
    private static final Map<String, String[]> FILENAME_TO_LABEL = buildMapping();

    private static Map<String, String[]> buildMapping() {
        Map<String, String[]> mapping = new LinkedHashMap<>();
        mapping.put("상업송장.pdf", new String[] {"상업송장 (Commercial Invoice)", "commercial_invoice"});
        mapping.put("포장명세서.pdf", new String[] {"포장명세서 (Packing List)", "packing_list"});
        mapping.put("수출신고서, 수출신고필증.pdf",
                new String[] {"수출신고서·수출신고필증 (Export Declaration)", "export_declaration"});
        mapping.put("가격신고서.pdf", new String[] {"가격신고서 (Price Declaration)", "price_declaration"});
        mapping.put("간이수출신고서.pdf",
                new String[] {"간이수출신고서 (Simplified Export Declaration)", "simplified_export_declaration"});
        mapping.put("관세감면신청서.pdf",
                new String[] {"관세감면신청서 (Tariff Reduction Application)", "tariff_reduction_application"});
        mapping.put("국내제조(포괄)확인서.pdf",
                new String[] {"국내제조(포괄)확인서 (Domestic Manufacture Certificate)", "domestic_manufacture_certificate"});
        mapping.put("선하증권(Bill of Lading).pdf", new String[] {"선하증권 (Bill of Lading)", "bill_of_lading"});
        mapping.put("원산지증명서.pdf", new String[] {"원산지증명서 (Certificate of Origin)", "certificate_of_origin"});
        return mapping;
    }

    public static void main(String[] args) throws IOException {
        Path templatesDir = ProjectPaths.templatesDir();
        Files.createDirectories(templatesDir);

        log("=== Bedrock 템플릿(필드 구조) 추출 시작 ===");
        log("대상 폴더: " + ProjectPaths.testDocsDir());

        ObjectWriter writer = JsonSupport.MAPPER.writerWithDefaultPrettyPrinter();

        int successCount = 0;
        int failCount = 0;

        for (Map.Entry<String, String[]> entry : FILENAME_TO_LABEL.entrySet()) {
            String filename = entry.getKey();
            String docLabel = entry.getValue()[0];
            String englishKey = entry.getValue()[1];
            String docName = englishKey.replace("_", "-");

            Path pdfPath = ProjectPaths.testDocsDir().resolve(filename);
            long start = System.currentTimeMillis();

            if (!Files.isRegularFile(pdfPath)) {
                double elapsed = (System.currentTimeMillis() - start) / 1000.0;
                log(String.format("[SKIP] %s -> 파일 없음 (%.2fs)", filename, elapsed));
                failCount++;
                continue;
            }

            ExtractionResult result = DocumentExtractor.extractTemplateStructure(
                    pdfPath.toString(), docLabel, docName);
            double elapsed = (System.currentTimeMillis() - start) / 1000.0;

            if (result.isSuccess()) {
                successCount++;
                Path outputPath = templatesDir.resolve(englishKey + "_template.json");
                writer.writeValue(outputPath.toFile(), result.getData());

                int fieldCount = result.getData().has("fields") ? result.getData().get("fields").size() : 0;
                log(String.format("[OK] %s -> %s (필드 %d개, %.2fs)", filename, outputPath, fieldCount, elapsed));
            } else {
                failCount++;
                log(String.format("[FAIL] %s -> %s (%.2fs)", filename, result.getError(), elapsed));
            }
        }

        log("=== 템플릿 추출 완료 ===");
        log(String.format("성공: %d / 실패: %d / 전체: %d", successCount, failCount, FILENAME_TO_LABEL.size()));
    }

    private static void log(String message) {
        System.out.println(message);
    }
}
