package com.customs.ai.tool;

import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Document Agent Tool: 팀원이 만든 Python 문서 생성기({@code bedrock/generate_document.py})를
 * 호출해 실제 서식(.docx)에 값을 채운 문서를 생성한다.
 *
 * <p>이 Tool은 {@link #FILLERS}에 등록된 문서 타입에 대해서만 동작한다. 등록되지 않은
 * 문서 타입은 {@link #supports(String)}가 false를 반환하므로, 호출하는 쪽(Orchestrator)이
 * 기존 LLM 생성 경로({@link GenerateDocumentTool})로 폴백해야 한다.
 *
 * <p>동작 순서:
 * <ol>
 *   <li>{@link TemplateFieldMapper}로 exportContext(Step1에서 실제로 입력받은 값) -&gt;
 *       Python values(JSON) 변환</li>
 *   <li>못 채운 필드는 LLM로 추론하지 않고 그대로 {@code required=true} 이슈로 만들어
 *       사용자에게 직접 입력을 요구한다 (LLM이 회사명/주소/대표자 같은 필드를 그럴듯하게
 *       지어내는 문제가 있었어서, 통관 서류 안전성을 위해 추론 보완 단계를 제거했다)</li>
 *   <li>values를 임시 JSON 파일로 저장하고 {@code python3 bedrock/generate_document.py} 실행</li>
 *   <li>생성된 .docx 경로를 반환 (S3 업로드/PDF 변환은 호출하는 쪽에서 StorageTool이 담당)</li>
 * </ol>
 */
@Component
public class PythonDocumentGeneratorTool {

    private static final Logger log = LoggerFactory.getLogger(PythonDocumentGeneratorTool.class);

    /**
     * doc_type(Python 쪽 snake_case 키) -> filler 구현 여부.
     * bedrock/document_fillers/__init__.py의 FILLERS 레지스트리와 반드시 동기화해야 한다.
     * 팀원이 새 filler를 추가하면 여기에도 추가해야 Python 경로를 탄다.
     */
    private static final Set<String> FILLERS = Set.of(
            "commercial_invoice",
            "packing_list",
            "simplified_export_declaration",
            "export_declaration",
            "price_declaration",
            "tariff_reduction_application",
            "domestic_manufacture_certificate",
            "bill_of_lading"
    );

    /** Agent가 쓰는 표시명(예: "간이수출신고서") -> Python doc_type 키. 필요에 따라 계속 추가한다. */
    private static final Map<String, String> DOCUMENT_TYPE_ALIASES = Map.ofEntries(
            Map.entry("Commercial Invoice", "commercial_invoice"),
            Map.entry("상업송장", "commercial_invoice"),
            Map.entry("commercial_invoice", "commercial_invoice"),
            Map.entry("Packing List", "packing_list"),
            Map.entry("포장명세서", "packing_list"),
            Map.entry("packing_list", "packing_list"),
            Map.entry("간이수출신고서", "simplified_export_declaration"),
            Map.entry("Simplified Export Declaration", "simplified_export_declaration"),
            Map.entry("simplified_export_declaration", "simplified_export_declaration"),
            Map.entry("수출신고서, 수출신고필증", "export_declaration"),
            Map.entry("수출신고서·수출신고필증", "export_declaration"),
            Map.entry("Export Declaration", "export_declaration"),
            Map.entry("export_declaration", "export_declaration"),
            Map.entry("가격신고서", "price_declaration"),
            Map.entry("Price Declaration", "price_declaration"),
            Map.entry("price_declaration", "price_declaration"),
            Map.entry("관세감면신청서", "tariff_reduction_application"),
            Map.entry("Tariff Reduction Application", "tariff_reduction_application"),
            Map.entry("tariff_reduction_application", "tariff_reduction_application"),
            Map.entry("국내제조(포괄)확인서", "domestic_manufacture_certificate"),
            Map.entry("Domestic Manufacture Certificate", "domestic_manufacture_certificate"),
            Map.entry("domestic_manufacture_certificate", "domestic_manufacture_certificate"),
            Map.entry("선하증권(Bill of Lading)", "bill_of_lading"),
            Map.entry("선하증권", "bill_of_lading"),
            Map.entry("Bill of Lading", "bill_of_lading"),
            Map.entry("bill_of_lading", "bill_of_lading")
    );

    private final TemplateFieldMapper templateFieldMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${python.executable:python3}")
    private String pythonExecutable;

    /** bedrock/generate_document.py 로 접근하기 위한 프로젝트 루트 (backend/ 기준 한 단계 위). */
    @Value("${python.project-root:..}")
    private String projectRoot;

    public PythonDocumentGeneratorTool(TemplateFieldMapper templateFieldMapper) {
        this.templateFieldMapper = templateFieldMapper;
    }

    /** 이 문서 타입(Agent 표시명 기준)이 Python 생성기로 처리 가능한지 확인한다. */
    public boolean supports(String documentTypeDisplayName) {
        return resolveDocType(documentTypeDisplayName) != null;
    }

    /** localDocxPath: 아직 S3에 업로드되지 않은 로컬 임시 파일 경로. 호출부(StorageTool)가 업로드 후 삭제해야 한다. */
    public record PythonGenerationResult(GeneratedDocumentDto document, Path localDocxPath,
                                          List<ValidationIssueDto> requiredFieldIssues) {}

    /**
     * @param documentTypeDisplayName Agent가 쓰는 표시명 (예: "간이수출신고서")
     * @param exportContext           수출 건 정보 (국가/품목/HS Code/수출자·수입자 등)
     */
    public PythonGenerationResult generate(String documentTypeDisplayName, Map<String, Object> exportContext) {
        return generate(documentTypeDisplayName, exportContext, Map.of());
    }

    public PythonGenerationResult generate(String documentTypeDisplayName, Map<String, Object> exportContext,
                                           Map<String, String> fieldOverrides) {
        String docType = resolveDocType(documentTypeDisplayName);
        if (docType == null) {
            throw new IllegalArgumentException("Python 생성기가 지원하지 않는 문서 타입입니다: " + documentTypeDisplayName);
        }

        TemplateFieldMapper.MappingResult mapping = templateFieldMapper.mapToValues(docType, exportContext, fieldOverrides);
        Map<String, Object> values = new LinkedHashMap<>(mapping.values());
        List<TemplateFieldMapper.UnfilledField> stillMissing = new ArrayList<>(mapping.unfilledFields());

        // 주의: 예전에는 여기서 LLM에게 "확실히 추론 가능한 것만" 채우도록 보완 요청을 했었다.
        // 그런데 실제로는 회사명/주소/대표자/사업자번호처럼 절대 추론할 수 없는 필드에도
        // Claude가 프롬프트 지시("모르면 비워두라")를 무시하고 그럴듯한 가짜 값(예: "한국화장품㈜",
        // "서울특별시 강남구 테헤란로 123", "김철수", "123-45-67890")을 지어내는 문제가 있었다.
        // 통관 서류에 허위 사업자 정보가 들어가는 건 빈 칸보다 훨씬 위험하므로, LLM 추론 없이
        // Step1에서 실제로 입력받은 값(exportContext)만 신뢰하고 나머지는 전부 필수 입력 이슈로
        // 남겨 사용자가 직접 채우게 한다.

        List<ValidationIssueDto> requiredIssues = stillMissing.stream()
                .map(f -> ValidationIssueDto.builder()
                        .severity("high")
                        .issueType("missing_required_field")
                        .documentType(documentTypeDisplayName)
                        .field(f.fieldName())
                        .message(String.format("'%s' 값을 자동으로 채울 수 없습니다. 직접 입력해주세요.", f.fieldName()))
                        .regulationReference(f.description())
                        .suggestion(String.format("'%s' 항목을 입력해주세요.", f.fieldName()))
                        .autoFixable(false)
                        .required(true)
                        .build())
                .toList();

        try {
            Path outputDocx = runPythonGenerator(docType, values);
            GeneratedDocumentDto dto = GeneratedDocumentDto.builder()
                    .documentType(documentTypeDisplayName)
                    .json(values)
                    .markdown("") // Python 경로는 docx가 원본이라 별도 markdown 표현을 만들지 않는다
                    .build();
            return new PythonGenerationResult(dto, outputDocx, requiredIssues);
        } catch (Exception e) {
            log.error("[PythonDocumentGeneratorTool] '{}' 문서 생성 실패", documentTypeDisplayName, e);
            throw new RuntimeException("Python 문서 생성 중 오류가 발생했습니다: " + e.getMessage(), e);
        }
    }

    private String resolveDocType(String displayName) {
        if (displayName == null) return null;
        String mapped = DOCUMENT_TYPE_ALIASES.get(displayName);
        if (mapped == null) {
            mapped = DOCUMENT_TYPE_ALIASES.get(displayName.trim());
        }
        return (mapped != null && FILLERS.contains(mapped)) ? mapped : null;
    }

    /**
     * values를 임시 JSON 파일로 저장하고 generate_document.py를 서브프로세스로 실행한다.
     *
     * <p>프로젝트 루트는 한 번만 절대경로로 계산해서 스크립트 경로/출력 경로/프로세스
     * 작업 디렉토리(cwd) 전부 동일한 기준으로 사용해야 한다. 이전에는 cwd를 프로젝트
     * 루트로 지정해놓고 스크립트 인자에 다시 상대경로("..")를 붙여서, 실제 실행 시점에
     * "프로젝트 루트에서 한 번 더 위로" 올라가버려 파일을 못 찾는 버그가 있었다
     * (cwd=project/, 인자=../bedrock/... → 실제로는 project/의 부모 아래 bedrock/를 찾음).
     */
    private Path runPythonGenerator(String docType, Map<String, Object> values) throws IOException, InterruptedException {
        Path tempValuesFile = Files.createTempFile("agent_values_", ".json");
        Files.writeString(tempValuesFile, objectMapper.writeValueAsString(values), StandardCharsets.UTF_8);

        String outputName = "agent_" + docType + "_" + UUID.randomUUID();
        Path projectRootPath = Path.of(projectRoot).toAbsolutePath().normalize();
        Path scriptPath = projectRootPath.resolve("bedrock").resolve("generate_document.py");

        if (!Files.isRegularFile(scriptPath)) {
            throw new RuntimeException("Python 문서 생성 스크립트를 찾을 수 없습니다: " + scriptPath);
        }

        ProcessBuilder pb = new ProcessBuilder(
                pythonExecutable, scriptPath.toString(),
                "--doc-type", docType,
                "--values-file", tempValuesFile.toAbsolutePath().toString(),
                "--output-name", outputName
        );
        pb.directory(projectRootPath.toFile());
        pb.redirectErrorStream(true);

        log.info("[PythonDocumentGeneratorTool] Python 프로세스 실행: {} (cwd={})", pb.command(), projectRootPath);
        Process process = pb.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        boolean finished = process.waitFor(60, TimeUnit.SECONDS);
        Files.deleteIfExists(tempValuesFile);

        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Python 문서 생성 프로세스가 시간 초과되었습니다 (60초).");
        }
        if (process.exitValue() != 0) {
            log.error("[PythonDocumentGeneratorTool] Python 프로세스 실패 (exit={}):\n{}", process.exitValue(), output);
            throw new RuntimeException("Python 문서 생성 프로세스가 실패했습니다: " + output);
        }
        log.info("[PythonDocumentGeneratorTool] Python 프로세스 출력:\n{}", output);

        Path outputDocx = projectRootPath.resolve("generated").resolve(outputName + ".docx");
        if (!Files.isRegularFile(outputDocx)) {
            throw new RuntimeException("생성된 문서 파일을 찾을 수 없습니다: " + outputDocx);
        }
        return outputDocx;
    }
}
