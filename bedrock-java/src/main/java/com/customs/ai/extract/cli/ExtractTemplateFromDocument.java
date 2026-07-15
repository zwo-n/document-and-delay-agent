package com.customs.ai.extract.cli;

import com.customs.ai.extract.core.DocumentExtractor;
import com.customs.ai.extract.core.ExtractionResult;
import com.customs.ai.extract.core.JsonSupport;
import com.fasterxml.jackson.databind.ObjectWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 값이 채워지지 않은(또는 placeholder로 채워진) "템플릿 예시" 문서 PDF를 한 건 업로드하면,
 * 그 문서의 칼럼명(필드명)과 데이터 타입 등 필드 구조를 추출해 templates/{key}_template.json
 * 으로 저장하는 CLI.
 *
 * <p>Python bedrock/extract_template_from_document.py에 대응한다. ExtractTemplates가
 * "테스트_검증용 문서/" 폴더의 정해진 9종 PDF를 한 번에 순회하는 배치인 반면, 이 CLI는
 * 임의의 PDF 한 건을 인자로 받아 템플릿 구조를 추출하는 범용 CLI다.
 *
 * <p>이 CLI는 실제 Amazon Bedrock Converse API를 호출한다 (Mock 모드 없음).
 *
 * <p>사용 예시 (bedrock-java/ 에서):
 * <pre>
 * ./gradlew run -PmainClass=com.customs.ai.extract.cli.ExtractTemplateFromDocument \
 *     -Pargs="--pdf /path/to/견본.pdf --label 베트남 원산지증명서 (Vietnam Certificate of Origin) --key vietnam_certificate_of_origin"
 * </pre>
 *
 * <p>결과는 templates/{key}_template.json 으로 저장된다. --key 를 생략하면 --label 로부터
 * 안전한 영문 키를 자동으로 유추하지만, 의미 있는 키를 얻으려면 --key 를 직접 지정하는 것을 권장한다.
 */
public final class ExtractTemplateFromDocument {

    private static final Pattern NON_ALNUM = Pattern.compile("[^0-9A-Za-z]+");

    private ExtractTemplateFromDocument() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> parsed = parseArgs(args);
        String pdf = parsed.get("pdf");
        String label = parsed.get("label");
        String key = parsed.getOrDefault("key", guessKeyFromLabel(label != null ? label : ""));

        if (pdf == null || label == null) {
            System.err.println("사용법: --pdf <PDF 경로> --label <문서 한글 라벨> [--key <영문 키>]");
            System.exit(2);
            return;
        }

        ExtractionResult result = run(pdf, label, key);
        System.exit(result.isSuccess() ? 0 : 1);
    }

    static ExtractionResult run(String pdfPath, String docLabel, String key) throws IOException {
        Path templatesDir = ProjectPaths.templatesDir();
        Files.createDirectories(templatesDir);

        log("=== 템플릿(필드 구조) 추출 시작 ===");
        log("PDF: " + pdfPath);
        log("문서 라벨: " + docLabel);
        log("저장 키: " + key);

        if (!Files.isRegularFile(Path.of(pdfPath))) {
            log("[FAIL] PDF 파일을 찾을 수 없습니다: " + pdfPath);
            return ExtractionResult.failure(null, "PDF 파일을 찾을 수 없습니다.", false, null);
        }

        String docName = key.replace("_", "-");
        long start = System.currentTimeMillis();
        ExtractionResult result = DocumentExtractor.extractTemplateStructure(pdfPath, docLabel, docName);
        double elapsed = (System.currentTimeMillis() - start) / 1000.0;

        if (!result.isSuccess()) {
            log(String.format("[FAIL] %s -> %s (%.2fs)", pdfPath, result.getError(), elapsed));
            return result;
        }

        Path outputPath = templatesDir.resolve(key + "_template.json");
        ObjectWriter writer = JsonSupport.MAPPER.writerWithDefaultPrettyPrinter();
        writer.writeValue(outputPath.toFile(), result.getData());

        int fieldCount = result.getData().has("fields") ? result.getData().get("fields").size() : 0;
        log(String.format("[OK] %s -> %s (필드 %d개, %.2fs)", pdfPath, outputPath, fieldCount, elapsed));
        log("=== 템플릿 추출 완료 ===");
        return result;
    }

    /** --key 가 생략된 경우, 라벨에서 영문/숫자만 추출해 snake_case 키를 유추한다. */
    private static String guessKeyFromLabel(String label) {
        String asciiPart = NON_ALNUM.matcher(label).replaceAll("_");
        asciiPart = trimUnderscore(asciiPart);
        return asciiPart.isEmpty() ? "document" : asciiPart.toLowerCase();
    }

    private static String trimUnderscore(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) == '_') {
            start++;
        }
        while (end > start && s.charAt(end - 1) == '_') {
            end--;
        }
        return s.substring(start, end);
    }

    /** 매우 단순한 "--flag value" 형태의 인자 파서 (값에 공백이 포함될 수 있는 --label 대응을 위해 그리디하게 처리). */
    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> result = new HashMap<>();
        String currentKey = null;
        StringBuilder currentValue = new StringBuilder();

        for (String arg : args) {
            if (arg.startsWith("--")) {
                if (currentKey != null) {
                    result.put(currentKey, currentValue.toString().strip());
                }
                currentKey = arg.substring(2);
                currentValue = new StringBuilder();
            } else if (currentKey != null) {
                if (currentValue.length() > 0) {
                    currentValue.append(' ');
                }
                currentValue.append(arg);
            }
        }
        if (currentKey != null) {
            result.put(currentKey, currentValue.toString().strip());
        }
        return result;
    }

    private static void log(String message) {
        System.out.println(message);
    }
}
