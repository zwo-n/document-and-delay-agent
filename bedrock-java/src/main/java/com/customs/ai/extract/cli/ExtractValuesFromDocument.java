package com.customs.ai.extract.cli;

import com.customs.ai.extract.config.EnvConfig;
import com.customs.ai.extract.core.DocumentExtractor;
import com.customs.ai.extract.core.ExtractionResult;
import com.customs.ai.extract.core.JsonSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 값이 이미 채워진 "완성된" 통관 서류 PDF를 업로드하면, templates/*.json에 정의된
 * 필드 구조(목적 B의 결과물)를 기준으로 실제 값을 추출해 extracted/*.json 으로 저장하는 CLI.
 *
 * <p>Python bedrock/extract_values_from_document.py에 대응한다. BatchTest(schemas.py의
 * DOCUMENT_SCHEMAS 기준 값 추출)와는 별도의 경로다. 이 CLI는 schemas.py(Schemas.java)를
 * 전혀 참조하지 않고, templates/ 폴더의 필드 구조 JSON을 그대로 추출 스키마로 사용한다.
 *
 * <p>Mock 모드(USE_MOCK=true, 기본값)에서는 실제 AWS 호출 없이 템플릿 필드 구조에 맞는
 * 더미 값을 생성해 저장한다. USE_MOCK=false 로 전환하면 실제 Bedrock Converse API를
 * 호출해 PDF의 실제 값을 추출한다.
 *
 * <p>사용 예시 (bedrock-java/ 에서):
 * <pre>
 * ./gradlew run -PmainClass=com.customs.ai.extract.cli.ExtractValuesFromDocument \
 *     -Pargs="--pdf 테스트_검증용 문서/상업송장.pdf --template-key commercial_invoice"
 * </pre>
 *
 * <p>결과는 extracted/{output-name 또는 template-key}.json 으로 저장된다.
 */
public final class ExtractValuesFromDocument {

    private static final Pattern NON_SAFE_CHARS = Pattern.compile("[^0-9A-Za-z_\\-]+");
    private static final Pattern LEADING_TRAILING_UNDERSCORE = Pattern.compile("^_+|_+$");

    private ExtractValuesFromDocument() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> parsed = parseArgs(args);
        String pdf = parsed.get("pdf");
        String template = parsed.get("template");
        String templateKey = parsed.get("template-key");
        String outputName = parsed.get("output-name");

        if (pdf == null) {
            System.err.println("사용법: --pdf <PDF 경로> (--template <템플릿 JSON 경로> | --template-key <키>) [--output-name <이름>]");
            System.exit(2);
            return;
        }

        Path templatePath;
        try {
            templatePath = resolveTemplatePath(template, templateKey);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(2);
            return;
        }

        String finalOutputName = outputName != null ? outputName : defaultOutputName(templateKey, pdf);

        ExtractionResult result = run(pdf, templatePath, finalOutputName);
        System.exit(result.isSuccess() ? 0 : 1);
    }

    static ExtractionResult run(String pdfPath, Path templatePath, String outputName) throws IOException {
        Path extractedDir = ProjectPaths.extractedDir();
        Files.createDirectories(extractedDir);

        String modeLabel = EnvConfig.isMockMode() ? "MOCK" : "REAL";
        log("=== 템플릿 기반 값 추출 시작 (모드: " + modeLabel + ") ===");
        log("PDF: " + pdfPath);
        log("템플릿: " + templatePath);

        if (!Files.isRegularFile(Path.of(pdfPath))) {
            log("[FAIL] PDF 파일을 찾을 수 없습니다: " + pdfPath);
            return ExtractionResult.failure(null, "PDF 파일을 찾을 수 없습니다.", false, null);
        }

        if (!Files.isRegularFile(templatePath)) {
            log("[FAIL] 템플릿 파일을 찾을 수 없습니다: " + templatePath);
            return ExtractionResult.failure(null, "템플릿 파일을 찾을 수 없습니다.", false, null);
        }

        JsonNode templateData = JsonSupport.MAPPER.readTree(templatePath.toFile());

        long start = System.currentTimeMillis();
        ExtractionResult result = DocumentExtractor.extractValuesFromTemplate(pdfPath, templateData, null);
        double elapsed = (System.currentTimeMillis() - start) / 1000.0;

        if (!result.isSuccess()) {
            log(String.format("[FAIL] %s -> %s (%.2fs)", pdfPath, result.getError(), elapsed));
            return result;
        }

        Path outputPath = ProjectPaths.extractedDir().resolve(outputName + ".json");
        ObjectWriter writer = JsonSupport.MAPPER.writerWithDefaultPrettyPrinter();
        writer.writeValue(outputPath.toFile(), result.getData());

        log(String.format("[OK] %s -> %s (%.2fs, mock=%s)", pdfPath, outputPath, elapsed, result.isMock()));
        log("=== 값 추출 완료 ===");
        return result;
    }

    private static Path resolveTemplatePath(String templateArg, String templateKeyArg) {
        if (templateArg != null) {
            return Path.of(templateArg);
        }
        if (templateKeyArg != null) {
            return ProjectPaths.templatesDir().resolve(templateKeyArg + "_template.json");
        }
        throw new IllegalArgumentException("--template 또는 --template-key 중 하나는 반드시 지정해야 합니다.");
    }

    private static String defaultOutputName(String templateKeyArg, String pdfPath) {
        if (templateKeyArg != null) {
            return templateKeyArg;
        }
        String filename = Path.of(pdfPath).getFileName().toString();
        int dotIdx = filename.lastIndexOf('.');
        String stem = dotIdx >= 0 ? filename.substring(0, dotIdx) : filename;
        String safe = NON_SAFE_CHARS.matcher(stem).replaceAll("_");
        safe = LEADING_TRAILING_UNDERSCORE.matcher(safe).replaceAll("");
        return safe.isEmpty() ? "document" : safe;
    }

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
