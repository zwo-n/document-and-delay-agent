package com.customs.ai.agent;

import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.*;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.repository.ProjectRepository;
import com.customs.ai.service.S3StorageService;
import com.customs.ai.tool.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * [LEGACY] 구 frontend(project/frontend)의 자연어 단발 요청 전용 진입점.
 *
 * <p><b>새 frontend-agent 메인 워크플로우에서는 사용하지 않는다.</b> frontend-agent는
 * {@code /api/workflow/sessions/**}({@link com.customs.ai.controller.ExportWorkflowController})만
 * 호출하며, 그 요청은 {@link BedrockAgentWorkflowOrchestrator}(또는 feature flag가 꺼져있으면
 * {@link LegacyExportWorkflowOrchestrator})로 처리된다. 이 클래스는 구 frontend가 계속 쓰고
 * 있는 {@code /api/agent/document} 엔드포인트({@link com.customs.ai.controller.DocumentAgentController})
 * 뒤에서만 호출되며, 삭제하지 않고 legacy 경로로만 유지한다.
 *
 * <p>이하는 원래 설계 설명이다. 하나의 Document Agent가 문서 생성, OCR, 검증,
 * Cross Document Validation을 모두 수행한다는 요구사항에 따라, 이 클래스는 사용자의
 * 자연어 요청을 보고 {@link ToolName} 중 어떤 것을 어떤 순서로 실행할지 스스로 결정한다
 * (Tool Calling 구조).
 *
 * <p>라우팅은 2단계로 이루어진다:
 * <ol>
 *   <li>{@link PromptTemplate#toolSelection}으로 Bedrock에 "이 요청엔 어떤 Tool이 필요한지" 판단을 위임</li>
 *   <li>Bedrock이 고른 Tool 목록을 이 클래스가 순서대로 실행하며 결과를 조합</li>
 * </ol>
 * LLM 판단이 실패하거나 모호할 경우를 위해, 요청에 명시적으로 채워진 필드
 * (targetDocumentTypes 2개 이상 등)를 보조 규칙으로 사용해 라우팅 실패를 방지한다.
 */
@Component
public class DocumentAgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(DocumentAgentOrchestrator.class);

    private static final String AVAILABLE_TOOLS_DESCRIPTION = """
            - KNOWLEDGE_SEARCH: Knowledge Base에서 규정/템플릿/필수항목/제출조건 검색
            - GENERATE_DOCUMENT: 검색 결과를 근거로 서류를 JSON+Markdown으로 생성
            - OCR: 업로드된 파일에서 텍스트 추출 (필요한 경우에만 실제 OCR 수행)
            - VALIDATION: 문서 하나의 내용을 검증 (누락/규정위반/형식오류 등)
            - CONSISTENCY_VALIDATION: 여러 문서 간 내용을 상호 대조
            - STORAGE: 생성/추출 결과를 DynamoDB/S3에 저장
            """;

    private final BedrockConverseClient bedrockClient;
    private final KnowledgeSearchTool knowledgeSearchTool;
    private final GenerateDocumentTool generateDocumentTool;
    private final OCRTool ocrTool;
    private final ValidationTool validationTool;
    private final ConsistencyValidationTool consistencyValidationTool;
    private final StorageTool storageTool;
    private final ProjectRepository projectRepository;
    private final DocumentRepository documentRepository;
    private final S3StorageService s3StorageService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DocumentAgentOrchestrator(BedrockConverseClient bedrockClient,
                                      KnowledgeSearchTool knowledgeSearchTool,
                                      GenerateDocumentTool generateDocumentTool,
                                      OCRTool ocrTool,
                                      ValidationTool validationTool,
                                      ConsistencyValidationTool consistencyValidationTool,
                                      StorageTool storageTool,
                                      ProjectRepository projectRepository,
                                      DocumentRepository documentRepository,
                                      S3StorageService s3StorageService) {
        this.bedrockClient = bedrockClient;
        this.knowledgeSearchTool = knowledgeSearchTool;
        this.generateDocumentTool = generateDocumentTool;
        this.ocrTool = ocrTool;
        this.validationTool = validationTool;
        this.consistencyValidationTool = consistencyValidationTool;
        this.storageTool = storageTool;
        this.projectRepository = projectRepository;
        this.documentRepository = documentRepository;
        this.s3StorageService = s3StorageService;
    }

    /**
     * 사용자 요청을 처리한다. 파일 업로드가 없는 순수 텍스트 요청(문서 생성, 정합성 비교, 질의응답)에 사용.
     */
    public AgentResponse handle(AgentRequest request) {
        List<ToolName> tools = selectTools(request, false);
        log.info("[DocumentAgent] 요청 처리 시작 - message='{}', 선택된 Tool={}", request.getMessage(), tools);
        return execute(request, tools, null, null, null);
    }

    /**
     * 파일이 첨부된 요청을 처리한다 (예: "이 파일 검토해줘"). OCR 필요 여부까지 Agent가 판단한다.
     */
    public AgentResponse handleWithFile(AgentRequest request, String fileName, String contentType, byte[] fileContent) {
        List<ToolName> tools = selectTools(request, true);
        log.info("[DocumentAgent] 파일 첨부 요청 처리 시작 - message='{}', file={}, 선택된 Tool={}",
                request.getMessage(), fileName, tools);
        return execute(request, tools, fileName, contentType, fileContent);
    }

    // ============================================================
    // Tool 선택 (Agent의 판단)
    // ============================================================

    private List<ToolName> selectTools(AgentRequest request, boolean hasFile) {
        // 명시적으로 2개 이상 문서가 지정된 "비교해줘" 요청은 LLM 판단 없이도 확정적으로 라우팅 가능
        if (request.getTargetDocumentTypes() != null && request.getTargetDocumentTypes().size() >= 2) {
            return List.of(ToolName.CONSISTENCY_VALIDATION);
        }

        String response = bedrockClient.converse(
                PromptTemplate.toolSelection(request.getMessage(), AVAILABLE_TOOLS_DESCRIPTION));

        List<ToolName> tools = parseToolSelection(response);
        if (!tools.isEmpty()) {
            return ensureStorageAfterGeneration(ensureOcrBeforeFileDependentTools(tools, hasFile));
        }

        // LLM 판단이 실패했을 때의 보조 규칙 (요청 필드 기반 폴백)
        log.warn("[DocumentAgent] Tool 선택 응답 파싱 실패, 요청 필드 기반 폴백 규칙을 사용합니다.");
        if (hasFile) {
            return List.of(ToolName.OCR, ToolName.VALIDATION);
        }
        if (request.getDocumentType() != null && !request.getDocumentType().isBlank()) {
            return List.of(ToolName.KNOWLEDGE_SEARCH, ToolName.GENERATE_DOCUMENT, ToolName.STORAGE);
        }
        return List.of(ToolName.KNOWLEDGE_SEARCH);
    }

    /**
     * 요구사항: "생성된 문서는 DynamoDB와 S3에 저장한다"는 항상 지켜져야 하는 규칙이므로,
     * LLM이 GENERATE_DOCUMENT를 선택했는데 STORAGE를 빠뜨렸다면 자동으로 보정한다.
     * (LLM의 Tool 선택 누락에 결과 정합성이 좌우되지 않도록 하는 안전장치.)
     */
    private List<ToolName> ensureStorageAfterGeneration(List<ToolName> tools) {
        if (tools.contains(ToolName.GENERATE_DOCUMENT) && !tools.contains(ToolName.STORAGE)) {
            List<ToolName> corrected = new ArrayList<>(tools);
            corrected.add(ToolName.STORAGE);
            log.info("[DocumentAgent] GENERATE_DOCUMENT 선택에 STORAGE가 누락되어 자동 보정: {}", corrected);
            return corrected;
        }
        return tools;
    }

    /**
     * 요구사항: "사용자가 문서를 업로드하면 파일 타입을 자동 판단한다" -> OCR은 파일이 첨부된 요청에서
     * VALIDATION/CONSISTENCY_VALIDATION의 입력을 만드는 선행 단계다. LLM이 파일 첨부 요청에서
     * OCR을 빠뜨리면 검증 대상 내용이 비어버리므로(ValidationTool이 실제로 건너뜀), 자동으로 보정한다.
     */
    private List<ToolName> ensureOcrBeforeFileDependentTools(List<ToolName> tools, boolean hasFile) {
        if (!hasFile || tools.contains(ToolName.OCR)) {
            return tools;
        }
        boolean needsOcr = tools.contains(ToolName.VALIDATION) || tools.contains(ToolName.CONSISTENCY_VALIDATION);
        if (!needsOcr) {
            return tools;
        }
        List<ToolName> corrected = new ArrayList<>();
        corrected.add(ToolName.OCR);
        corrected.addAll(tools);
        log.info("[DocumentAgent] 파일 첨부 요청에서 OCR이 누락되어 자동 보정: {}", corrected);
        return corrected;
    }

    @SuppressWarnings("unchecked")
    private List<ToolName> parseToolSelection(String response) {
        try {
            int start = response.indexOf('{');
            int end = response.lastIndexOf('}');
            if (start < 0 || end < 0) return List.of();

            Map<String, Object> parsed = objectMapper.readValue(
                    response.substring(start, end + 1), new TypeReference<>() {});
            List<String> rawTools = (List<String>) parsed.getOrDefault("tools", List.of());

            List<ToolName> tools = new ArrayList<>();
            for (String raw : rawTools) {
                try {
                    tools.add(ToolName.valueOf(raw.trim()));
                } catch (IllegalArgumentException ignored) {
                    log.warn("[DocumentAgent] 알 수 없는 Tool 이름 무시: {}", raw);
                }
            }
            return tools;
        } catch (Exception e) {
            return List.of();
        }
    }

    // ============================================================
    // Tool 실행 (선택된 순서대로)
    // ============================================================

    private AgentResponse execute(AgentRequest request, List<ToolName> tools,
                                   String fileName, String contentType, byte[] fileContent) {
        Project project = resolveProject(request.getProjectId());

        List<String> knowledgeRefs = new ArrayList<>();
        GeneratedDocumentDto generatedDocument = null;
        List<ValidationIssueDto> allIssues = new ArrayList<>();
        CrossValidationDto crossValidation = null;
        String ocrOrDocumentContent = null;
        List<String> suggestions = new ArrayList<>();

        for (ToolName tool : tools) {
            switch (tool) {
                case KNOWLEDGE_SEARCH -> {
                    List<String> results = runKnowledgeSearch(request, project);
                    knowledgeRefs.addAll(results);
                }
                case OCR -> {
                    if (fileContent != null) {
                        OCRTool.OcrResult result = ocrTool.extractText(fileName, contentType, fileContent);
                        ocrOrDocumentContent = result.text();
                        log.info("[DocumentAgent] OCR 판단 결과: kind={}, usedOcr={}", result.kind(), result.usedOcr());
                    }
                }
                case GENERATE_DOCUMENT -> {
                    Map<String, Object> exportContext = buildExportContext(project, request);
                    String docType = request.getDocumentType() != null ? request.getDocumentType() : "Commercial Invoice";
                    generatedDocument = generateDocumentTool.generate(docType, exportContext, knowledgeRefs);
                }
                case VALIDATION -> {
                    String docType = request.getDocumentType() != null ? request.getDocumentType()
                            : (generatedDocument != null ? generatedDocument.getDocumentType() : "GENERAL");
                    String content = resolveValidationContent(ocrOrDocumentContent, generatedDocument, project, docType);
                    List<ValidationIssueDto> issues = validationTool.validate(docType, content, knowledgeRefs);
                    allIssues.addAll(issues);
                }
                case CONSISTENCY_VALIDATION -> {
                    Map<String, String> contentsByType = resolveDocumentsForComparison(project, request);
                    crossValidation = consistencyValidationTool.compare(contentsByType);
                }
                case STORAGE -> {
                    if (generatedDocument != null && project != null) {
                        generatedDocument = storageTool.saveGeneratedDocument(project.getProjectId(), generatedDocument);
                    } else if (fileContent != null && project != null) {
                        String s3Key = storageTool.uploadOriginal(project.getProjectId(), fileName, fileContent, contentType);
                        storageTool.saveOcrResult(project.getProjectId(), request.getDocumentType(),
                                fileName, contentType, s3Key, ocrOrDocumentContent);
                    }
                }
            }
        }

        suggestions.addAll(allIssues.stream()
                .map(ValidationIssueDto::getSuggestion)
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .collect(Collectors.toList()));

        List<ValidationIssueDto> errors = allIssues.stream()
                .filter(i -> "high".equalsIgnoreCase(i.getSeverity()))
                .collect(Collectors.toList());
        List<ValidationIssueDto> warnings = allIssues.stream()
                .filter(i -> !"high".equalsIgnoreCase(i.getSeverity()))
                .collect(Collectors.toList());

        return AgentResponse.builder()
                .summary(buildSummary(tools, generatedDocument, allIssues, crossValidation))
                .toolsExecuted(tools.stream().map(Enum::name).collect(Collectors.toList()))
                .documentType(request.getDocumentType() != null ? request.getDocumentType()
                        : (generatedDocument != null ? generatedDocument.getDocumentType() : null))
                .errors(errors)
                .warnings(warnings)
                .suggestions(suggestions)
                .generatedDocument(generatedDocument)
                .crossValidation(crossValidation)
                .references(knowledgeRefs)
                .build();
    }

    // ============================================================
    // 보조 메서드
    // ============================================================

    private Project resolveProject(String projectId) {
        if (projectId == null || projectId.isBlank()) return null;
        return projectRepository.findById(projectId).orElse(null);
    }

    private List<String> runKnowledgeSearch(AgentRequest request, Project project) {
        String country = request.getCountry() != null ? request.getCountry() : (project != null ? project.getCountry() : "");
        String item = request.getItem() != null ? request.getItem() : (project != null ? project.getItem() : "");
        String hsCode = request.getHsCode() != null ? request.getHsCode() : (project != null ? project.getHsCode() : "");
        String documentType = request.getDocumentType() != null ? request.getDocumentType() : "";

        if (documentType.isBlank()) {
            return knowledgeSearchTool.search(request.getMessage());
        }
        return knowledgeSearchTool.searchForGeneration(country, item, hsCode, documentType);
    }

    private Map<String, Object> buildExportContext(Project project, AgentRequest request) {
        Map<String, Object> context = new LinkedHashMap<>();
        if (project != null) {
            context.put("case_id", project.getProjectId());
            context.put("title", project.getTitle());
            context.put("export_country", project.getExportCountry());
            context.put("import_country", project.getCountry());
            context.put("item_name", project.getItem());
            context.put("hs_code", project.getHsCode());
            context.put("quantity", project.getQuantity());
            context.put("total_price", project.getTotalPrice());
            context.put("currency", project.getCurrency());
        } else {
            context.put("import_country", request.getCountry());
            context.put("item_name", request.getItem());
            context.put("hs_code", request.getHsCode());
        }
        return context;
    }

    /**
     * 검증할 내용을 결정한다. 이번 요청에서 방금 OCR/생성한 내용이 있으면 그걸 우선 쓰고,
     * 없으면(예: "이전에 만든 Invoice 검토해줘"처럼 파일 첨부 없이 기존 문서를 재검토하는 요청)
     * DynamoDB에 이미 저장된 문서를 찾아 S3에서 실제 내용을 읽어온다.
     * (이 폴백이 없으면 재검토 요청은 항상 "검증 대상 내용이 비어있음"으로 조용히 실패한다.)
     */
    private String resolveValidationContent(String ocrContent, GeneratedDocumentDto generatedDocument,
                                             Project project, String documentType) {
        if (ocrContent != null && !ocrContent.isBlank()) return ocrContent;
        if (generatedDocument != null && generatedDocument.getMarkdown() != null) return generatedDocument.getMarkdown();
        if (project != null && documentType != null) {
            String stored = loadStoredDocumentContent(project.getProjectId(), documentType);
            if (stored != null && !stored.isBlank()) return stored;
        }
        return "";
    }

    /** DynamoDB에 저장된 문서 row를 찾아, OCR 결과가 있으면 그걸, 없으면 S3에 저장된 생성 문서를 읽어온다. */
    private String loadStoredDocumentContent(String projectId, String documentType) {
        return documentRepository.findByProjectIdAndDocumentType(projectId, documentType)
                .map(doc -> {
                    if (doc.getOcrResult() != null && !doc.getOcrResult().isBlank()) {
                        return doc.getOcrResult();
                    }
                    if (doc.getGeneratedS3Key() != null) {
                        return downloadGeneratedContent(doc.getGeneratedS3Key());
                    }
                    return null;
                })
                .orElse(null);
    }

    /** generated/ S3 key의 JSON({"json":..,"markdown":..})에서 markdown을 꺼낸다. 실패 시 원문 그대로 반환. */
    private String downloadGeneratedContent(String s3Key) {
        try {
            byte[] bytes = s3StorageService.download(s3Key);
            String raw = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            Map<String, Object> parsed = objectMapper.readValue(raw, new TypeReference<>() {});
            Object markdown = parsed.get("markdown");
            return markdown != null ? markdown.toString() : raw;
        } catch (Exception e) {
            log.warn("[DocumentAgent] S3 생성 문서 다운로드/파싱 실패 (key={}): {}", s3Key, e.getMessage());
            return null;
        }
    }

    /** Cross Document Validation 대상 문서들의 내용을 프로젝트에서 모아온다 (OCR 결과 또는 S3에 저장된 생성 문서). */
    private Map<String, String> resolveDocumentsForComparison(Project project, AgentRequest request) {
        Map<String, String> contents = new LinkedHashMap<>();
        if (project == null) return contents;

        List<ProjectDocument> allDocs = documentRepository.findByProjectId(project.getProjectId());
        List<String> targetTypes = request.getTargetDocumentTypes();

        for (ProjectDocument doc : allDocs) {
            if (targetTypes != null && !targetTypes.isEmpty() && !targetTypes.contains(doc.getDocumentType())) {
                continue;
            }
            String content = doc.getOcrResult() != null && !doc.getOcrResult().isBlank() ? doc.getOcrResult()
                    : (doc.getGeneratedS3Key() != null ? downloadGeneratedContent(doc.getGeneratedS3Key()) : null);
            if (content != null && !content.isBlank()) {
                contents.put(doc.getDocumentType(), content);
            }
        }
        return contents;
    }

    private String buildSummary(List<ToolName> tools, GeneratedDocumentDto generatedDocument,
                                 List<ValidationIssueDto> issues, CrossValidationDto crossValidation) {
        StringBuilder sb = new StringBuilder();
        sb.append("실행된 작업: ").append(tools.stream().map(Enum::name).collect(Collectors.joining(" -> "))).append(". ");

        if (generatedDocument != null) {
            sb.append("'").append(generatedDocument.getDocumentType()).append("' 문서를 생성했습니다. ");
        }
        if (!issues.isEmpty()) {
            long highCount = issues.stream().filter(i -> "high".equalsIgnoreCase(i.getSeverity())).count();
            sb.append(String.format("검증 이슈 %d건 발견 (높음 %d건). ", issues.size(), highCount));
        }
        if (crossValidation != null) {
            sb.append(crossValidation.isHasMismatch()
                    ? "문서 간 불일치 항목이 발견되었습니다. "
                    : "문서 간 내용이 모두 일치합니다. ");
        }
        return sb.toString().trim();
    }
}
