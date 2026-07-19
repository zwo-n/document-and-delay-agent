package com.customs.ai.agent;

import com.customs.ai.dto.agent.CrossValidationDto;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.dto.workflow.ReviewResultResponse;
import com.customs.ai.event.AgentEventPublisher;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.repository.ProjectRepository;
import com.customs.ai.service.DocumentService;
import com.customs.ai.service.S3StorageService;
import com.customs.ai.tool.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.*;
import java.util.stream.Collectors;

/**
 * [LEGACY] 고정 파이프라인 방식의 Step2 실행부.
 *
 * <p><b>이 클래스는 더 이상 메인 실행 경로가 아니다.</b> {@code aws.bedrock.agent.enabled=true}일
 * 때는 {@link BedrockAgentWorkflowOrchestrator}(실제 Amazon Bedrock Agent 기반, Agent가
 * action 실행 결과를 보고 다음 action을 스스로 선택)가 대신 사용된다. 이 클래스는
 * {@code aws.bedrock.agent.enabled=false}이거나 Bedrock Agent 리소스가 아직 준비되지 않은
 * 환경을 위한 롤백/fallback 경로로만 유지된다 - {@link com.customs.ai.controller.ExportWorkflowController}가
 * 이 두 Orchestrator 중 어느 것을 쓸지 feature flag로 분기한다.
 *
 * <p>"업로드된 문서 여러 개를 순회하며 OCR -> KB검색 -> 누락서류생성 -> 전체검증 -> 문서간비교"를
 * Java 코드로 고정된 순서로 수행한다 (Agent가 판단하는 게 아니라 이 클래스가 순서를 하드코딩함).
 * 기존 Tool 6종(KnowledgeSearchTool/GenerateDocumentTool/OCRTool/ValidationTool/
 * ConsistencyValidationTool/StorageTool)과 DocumentService(추천 로직)를 그대로 재사용하며,
 * 이 Tool들은 {@link BedrockAgentWorkflowOrchestrator} 경로에서도 Action Group adapter
 * ({@link com.customs.ai.controller.AgentToolsController})를 통해 동일하게 재사용된다.
 */
@Component
public class LegacyExportWorkflowOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(LegacyExportWorkflowOrchestrator.class);

    private final ProjectRepository projectRepository;
    private final DocumentRepository documentRepository;
    private final DocumentService documentService;
    private final KnowledgeSearchTool knowledgeSearchTool;
    private final GenerateDocumentTool generateDocumentTool;
    private final OCRTool ocrTool;
    private final ValidationTool validationTool;
    private final ConsistencyValidationTool consistencyValidationTool;
    private final StorageTool storageTool;
    private final S3StorageService s3StorageService;
    private final PythonDocumentGeneratorTool pythonGeneratorTool;
    private final DocxToPdfConverter docxToPdfConverter;
    private final WorkflowSessionStore sessionStore;
    private final AgentEventPublisher events;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public LegacyExportWorkflowOrchestrator(ProjectRepository projectRepository,
                                       DocumentRepository documentRepository,
                                       DocumentService documentService,
                                       KnowledgeSearchTool knowledgeSearchTool,
                                       GenerateDocumentTool generateDocumentTool,
                                       OCRTool ocrTool,
                                       ValidationTool validationTool,
                                       ConsistencyValidationTool consistencyValidationTool,
                                       StorageTool storageTool,
                                       S3StorageService s3StorageService,
                                       PythonDocumentGeneratorTool pythonGeneratorTool,
                                       DocxToPdfConverter docxToPdfConverter,
                                       WorkflowSessionStore sessionStore,
                                       AgentEventPublisher events) {
        this.projectRepository = projectRepository;
        this.documentRepository = documentRepository;
        this.documentService = documentService;
        this.knowledgeSearchTool = knowledgeSearchTool;
        this.generateDocumentTool = generateDocumentTool;
        this.ocrTool = ocrTool;
        this.validationTool = validationTool;
        this.consistencyValidationTool = consistencyValidationTool;
        this.storageTool = storageTool;
        this.s3StorageService = s3StorageService;
        this.pythonGeneratorTool = pythonGeneratorTool;
        this.docxToPdfConverter = docxToPdfConverter;
        this.sessionStore = sessionStore;
        this.events = events;
    }

    /** Step2 전체 실행: OCR -> KB검색 -> 누락서류확인/생성 -> 전체검토 -> 문서간비교. */
    public ReviewResultResponse runDocumentReview(String sessionId) {
        Project project = getProjectOrThrow(sessionId);
        WorkflowSession session = sessionStore.getOrCreate(sessionId);
        session.setCurrentStep(WorkflowSession.Step.DOCUMENT_REVIEW);

        events.taskStarted(sessionId, "Document Agent 실행", "업로드 문서 분석을 시작합니다.");

        try {
            List<ProjectDocument> uploaded = runOcrOnUploadedDocuments(sessionId, project);
            List<GeneratedDocumentDto> newlyGenerated = fillMissingDocuments(sessionId, project, uploaded);
            List<String> stillMissing = List.of(); // KB에서 생성 실패한 경우 fillMissingDocuments 내부 로그로 확인 가능, 응답엔 빈 리스트로 단순화

            List<ProjectDocument> allDocs = documentService.getDocuments(sessionId);
            List<ValidationIssueDto> allIssues = runFullReview(sessionId, project, allDocs);
            CrossValidationDto crossValidation = runConsistencyCheck(sessionId, project, allDocs);

            events.taskCompleted(sessionId, "Document Agent 실행", "검토가 완료되었습니다.");
            session.setCurrentStep(WorkflowSession.Step.AWAITING_DECISION);

            return buildReviewResponse(sessionId, newlyGenerated, allDocs, stillMissing, allIssues, crossValidation);
        } catch (Exception e) {
            log.error("[LegacyExportWorkflowOrchestrator] Step2 실행 중 오류 (sessionId={})", sessionId, e);
            events.error(sessionId, "Document Agent 실행 중 오류가 발생했습니다: " + e.getMessage());
            throw e;
        } finally {
            events.complete(sessionId);
        }
    }

    /**
     * Step2-1 재검토: 사용자가 문서를 수정하면 생성/OCR은 다시 하지 않고
     * 검증 -> 문서간비교 -> 규정검토만 다시 수행한다.
     *
     * @param updatedDocumentContents 문서 전체 내용을 통째로 교체하는 방식 (기존)
     * @param fieldEdits              이슈 목록의 "수정" 버튼에서 발생하는 필드 단위 수정 (신규)
     */
    public ReviewResultResponse reviseAndReReview(String sessionId, Map<String, String> updatedDocumentContents,
                                                   List<com.customs.ai.dto.workflow.FieldEdit> fieldEdits) {
        Project project = getProjectOrThrow(sessionId);
        WorkflowSession session = sessionStore.getOrCreate(sessionId);

        events.taskStarted(sessionId, "재검토", "수정된 문서를 반영하여 검토 단계부터 다시 수행합니다.");

        try {
            if (updatedDocumentContents != null) {
                for (Map.Entry<String, String> entry : updatedDocumentContents.entrySet()) {
                    applyDocumentEdit(sessionId, entry.getKey(), entry.getValue());
                    session.addRevisionNote(String.format("'%s' 문서 수정", entry.getKey()));
                    events.info(sessionId, String.format("'%s' 문서 내용이 수정되었습니다.", entry.getKey()));
                }
            }

            if (fieldEdits != null) {
                for (com.customs.ai.dto.workflow.FieldEdit edit : fieldEdits) {
                    applyFieldEdit(sessionId, edit);
                    session.addRevisionNote(String.format("'%s'의 '%s' 필드 수정 -> %s",
                            edit.getDocumentType(), edit.getField(), edit.getValue()));
                    events.info(sessionId, String.format("'%s' 문서의 '%s' 필드가 수정되었습니다.",
                            edit.getDocumentType(), edit.getField()));
                }
            }

            // 재검토 화면에서 "부족한 정보"를 텍스트 입력 대신 서류 업로드로 보완한 경우
            // (부족한 정보 입력 패널의 파일 업로드 버튼), 그 파일은 OCR이 아직 안 된 상태로
            // 저장돼 있다. Step2 최초 실행과 동일한 OCR 단계를 여기서도 한 번 더 돌려서,
            // 새로 올라온 파일의 텍스트를 추출하고 그 결과를 검증 단계에 반영한다.
            runOcrOnUploadedDocuments(sessionId, project);

            List<ProjectDocument> allDocs = documentService.getDocuments(sessionId);
            List<ValidationIssueDto> allIssues = runFullReview(sessionId, project, allDocs);
            CrossValidationDto crossValidation = runConsistencyCheck(sessionId, project, allDocs);

            events.taskCompleted(sessionId, "재검토", "재검토가 완료되었습니다.");
            session.setCurrentStep(WorkflowSession.Step.AWAITING_DECISION);

            return buildReviewResponse(sessionId, List.of(), allDocs, List.of(), allIssues, crossValidation);
        } finally {
            events.complete(sessionId);
        }
    }

    // ============================================================
    // 세부 단계
    // ============================================================

    /** 1~3. 업로드 문서 분석 + 이미지 여부 판단 + (필요시) OCR 수행. */
    private List<ProjectDocument> runOcrOnUploadedDocuments(String sessionId, Project project) {
        List<ProjectDocument> uploaded = documentService.getDocuments(sessionId).stream()
                .filter(d -> d.getS3Key() != null && (d.getOcrResult() == null || d.getOcrResult().isBlank()))
                .collect(Collectors.toList());

        events.info(sessionId, String.format("업로드된 문서 %d건을 분석합니다.", uploaded.size()));

        for (ProjectDocument doc : uploaded) {
            events.toolStarted(sessionId, ToolName.OCR.name(), doc.getDocumentType(),
                    String.format("'%s' 문서 타입 판단 및 OCR 수행 중", doc.getDocumentType()));
            try {
                byte[] content = s3StorageService.download(doc.getS3Key());
                OCRTool.OcrResult result = ocrTool.extractText(doc.getFileName(), doc.getFileType(), content);
                storageTool.saveOcrResult(sessionId, doc.getDocumentType(), doc.getFileName(), doc.getFileType(),
                        doc.getS3Key(), result.text());
                events.toolCompleted(sessionId, ToolName.OCR.name(), doc.getDocumentType(),
                        String.format("'%s' 처리 완료 (%s, OCR 사용: %s)", doc.getDocumentType(), result.kind(), result.usedOcr()));
            } catch (Exception e) {
                log.warn("[LegacyExportWorkflowOrchestrator] OCR 처리 실패 (documentType={}): {}", doc.getDocumentType(), e.getMessage());
                events.warning(sessionId, String.format("'%s' 문서 OCR 처리 중 문제가 발생했습니다: %s", doc.getDocumentType(), e.getMessage()));
            }
        }
        return documentService.getDocuments(sessionId);
    }

    /** 4~8. KB 검색 + 국가/품목 규정 조회 + 필요서류 목록 생성 + 누락서류 확인 + 자동 생성. */
    private List<GeneratedDocumentDto> fillMissingDocuments(String sessionId, Project project, List<ProjectDocument> uploaded) {
        events.toolStarted(sessionId, ToolName.KNOWLEDGE_SEARCH.name(), "필요 서류 목록 조회",
                String.format("%s / %s 규정을 기반으로 필요 서류 목록을 조회합니다.", project.getCountry(), project.getItem()));
        List<ProjectDocument> recommended = documentService.recommendDocuments(project);
        events.toolCompleted(sessionId, ToolName.KNOWLEDGE_SEARCH.name(), "필요 서류 목록 조회",
                String.format("필요 서류 %d건을 확인했습니다.", recommended.size()));

        Set<String> uploadedTypes = uploaded.stream()
                .map(d -> normalize(d.getDocumentType()))
                .collect(Collectors.toSet());

        List<ProjectDocument> missing = recommended.stream()
                .filter(d -> Boolean.TRUE.equals(d.getRequired()))
                .filter(d -> !uploadedTypes.contains(normalize(d.getDocumentType())))
                .collect(Collectors.toList());

        if (missing.isEmpty()) {
            events.info(sessionId, "누락된 필수 서류가 없습니다.");
            return List.of();
        }
        events.warning(sessionId, String.format("누락된 필수 서류 %d건을 발견했습니다: %s",
                missing.size(), missing.stream().map(ProjectDocument::getDocumentType).collect(Collectors.joining(", "))));

        List<GeneratedDocumentDto> generated = new ArrayList<>();
        for (ProjectDocument doc : missing) {
            String docType = doc.getDocumentType();
            try {
                GeneratedDocumentDto dto = pythonGeneratorTool.supports(docType)
                        ? generateViaPython(sessionId, project, docType)
                        : generateViaLlm(sessionId, project, docType);
                generated.add(dto);
            } catch (Exception e) {
                log.warn("[ExportWorkflowOrchestrator] 누락 서류 생성 실패 (documentType={}): {}", docType, e.getMessage());
                events.warning(sessionId, String.format("'%s' 자동 생성에 실패했습니다: %s", docType, e.getMessage()));
            }
        }
        return generated;
    }

    /**
     * 팀원이 만든 Python 문서 생성기(bedrock/generate_document.py)로 실제 서식(.docx)에 값을 채워
     * 문서를 만든다. PythonDocumentGeneratorTool.FILLERS에 등록된 문서 타입만 이 경로를 탄다
     * (현재는 "간이수출신고서" 1종). 못 채운 필드는 required=true 이슈로 만들어 반환한다.
     */
    private GeneratedDocumentDto generateViaPython(String sessionId, Project project, String docType) throws Exception {
        events.toolStarted(sessionId, "PYTHON_GENERATE_DOCUMENT", docType,
                String.format("'%s' 실제 서식 문서 생성 중 (Python)", docType));

        Map<String, Object> context = buildExportContext(project);
        PythonDocumentGeneratorTool.PythonGenerationResult result = pythonGeneratorTool.generate(docType, context);

        if (!result.requiredFieldIssues().isEmpty()) {
            storageTool.saveValidationResult(sessionId, docType, result.requiredFieldIssues());
            events.warning(sessionId, String.format("'%s' 문서에 사용자 입력이 필요한 필수 항목 %d건이 있습니다.",
                    docType, result.requiredFieldIssues().size()));
        }

        byte[] docxBytes = java.nio.file.Files.readAllBytes(result.localDocxPath());
        byte[] pdfBytes = docxToPdfConverter.convertToPdf(result.localDocxPath())
                .map(path -> {
                    try {
                        return java.nio.file.Files.readAllBytes(path);
                    } catch (java.io.IOException e) {
                        return null;
                    }
                }).orElse(null);

        GeneratedDocumentDto dto = storageTool.saveGeneratedFile(sessionId, result.document(), docxBytes, pdfBytes);
        cleanupLocalFile(result.localDocxPath());

        events.toolCompleted(sessionId, "PYTHON_GENERATE_DOCUMENT", docType,
                String.format("'%s' 생성 완료 (PDF 변환: %s)", docType, pdfBytes != null ? "성공" : "건너뜀"));
        return dto;
    }

    /** 기존 LLM 자유생성 경로 (Python filler가 없는 나머지 문서 타입에 대한 폴백). */
    private GeneratedDocumentDto generateViaLlm(String sessionId, Project project, String docType) {
        events.toolStarted(sessionId, ToolName.GENERATE_DOCUMENT.name(), docType, String.format("'%s' 자동 생성 중", docType));
        List<String> refs = knowledgeSearchTool.searchForGeneration(
                project.getExportCountry(), project.getCountry(), project.getItem(), project.getHsCode(), docType);
        Map<String, Object> context = buildExportContext(project);
        GeneratedDocumentDto dto = generateDocumentTool.generate(docType, context, refs);
        dto = storageTool.saveGeneratedDocument(sessionId, dto);
        events.toolCompleted(sessionId, ToolName.GENERATE_DOCUMENT.name(), docType, String.format("'%s' 생성 완료", docType));
        return dto;
    }

    private void cleanupLocalFile(java.nio.file.Path path) {
        try {
            java.nio.file.Files.deleteIfExists(path);
        } catch (java.io.IOException e) {
            log.warn("[ExportWorkflowOrchestrator] 임시 파일 삭제 실패: {}", path);
        }
    }

    /**
     * 9, 11, 12. 생성 문서 + 업로드 문서 전체 검토 (규정 기반 검토 + 수정 제안 포함).
     *
     * <p>두 검증을 모두 실행해서 합친다:
     * <ol>
     *   <li>{@link ValidationTool#validateProject}: 팀원의 규칙+KB 기반 검증(HS Code 유효성,
     *       세관장확인 법령상 필수서류, Cross-doc 수량/품목명 대조, KB 규정원문 대조).
     *       규칙 기반이라 LLM 자유판단보다 정확도가 높아 우선 실행한다.</li>
     *   <li>{@link ValidationTool#validate}(문서별 LLM 검증): 팀원 로직이 다루지 않는
     *       자유형식 항목(라벨 조건, 국가별 제출조건 등)을 보완한다.</li>
     * </ol>
     */
    private List<ValidationIssueDto> runFullReview(String sessionId, Project project, List<ProjectDocument> allDocs) {
        List<ValidationIssueDto> allIssues = new ArrayList<>(runProjectLevelValidation(sessionId, project));

        List<ProjectDocument> reviewable = allDocs.stream()
                .filter(d -> !ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(d.getDocumentType()))
                .collect(Collectors.toList());

        events.info(sessionId, String.format("문서 %d건에 대한 규정 기반 검토를 시작합니다.", reviewable.size()));

        for (ProjectDocument doc : reviewable) {
            String content = resolveContent(doc);
            if (content == null || content.isBlank()) continue;

            events.toolStarted(sessionId, ToolName.VALIDATION.name(), doc.getDocumentType(),
                    String.format("'%s' 검토 중", doc.getDocumentType()));
            try {
                List<String> refs = knowledgeSearchTool.searchForValidation(
                        project.getExportCountry(), project.getCountry(), project.getItem(), project.getHsCode(), doc.getDocumentType());
                List<ValidationIssueDto> issues = validationTool.validate(doc.getDocumentType(), content, refs);
                storageTool.saveValidationResult(sessionId, doc.getDocumentType(), issues);
                allIssues.addAll(issues);

                long warnCount = issues.stream().filter(i -> !"high".equalsIgnoreCase(i.getSeverity())).count();
                long errCount = issues.size() - warnCount;
                events.toolCompleted(sessionId, ToolName.VALIDATION.name(), doc.getDocumentType(),
                        String.format("'%s' 검토 완료 (오류 %d건, 경고 %d건)", doc.getDocumentType(), errCount, warnCount));
                for (ValidationIssueDto issue : issues) {
                    if ("high".equalsIgnoreCase(issue.getSeverity())) {
                        events.warning(sessionId, String.format("[%s] %s", doc.getDocumentType(), issue.getMessage()));
                    }
                }
            } catch (Exception e) {
                log.warn("[ExportWorkflowOrchestrator] 검증 실패 (documentType={}): {}", doc.getDocumentType(), e.getMessage());
                events.warning(sessionId, String.format("'%s' 검토 중 문제가 발생했습니다: %s", doc.getDocumentType(), e.getMessage()));
            }
        }
        return allIssues;
    }

    /**
     * 팀원의 규칙+KB 기반 프로젝트 전체 검증을 실행한다. DocumentService.validate()는 내부적으로
     * GENERAL 문서 타입에 결과를 저장하므로, StorageTool.saveValidationResult()를 별도로 부를
     * 필요가 없다 (이미 저장 로직을 포함하고 있음).
     */
    private List<ValidationIssueDto> runProjectLevelValidation(String sessionId, Project project) {
        events.toolStarted(sessionId, ToolName.VALIDATION.name(), "프로젝트 전체 규칙기반 검토",
                "HS Code 유효성, 세관장확인 법령상 필수서류, 문서 간 대조, 규정 원문 검토를 수행합니다.");
        try {
            List<ValidationIssueDto> issues = validationTool.validateProject(project);
            long highCount = issues.stream().filter(i -> "high".equalsIgnoreCase(i.getSeverity())).count();
            events.toolCompleted(sessionId, ToolName.VALIDATION.name(), "프로젝트 전체 규칙기반 검토",
                    String.format("이슈 %d건 발견 (높음 %d건)", issues.size(), highCount));
            for (ValidationIssueDto issue : issues) {
                if ("high".equalsIgnoreCase(issue.getSeverity())) {
                    events.warning(sessionId, issue.getMessage());
                }
            }
            return issues;
        } catch (Exception e) {
            log.warn("[ExportWorkflowOrchestrator] 프로젝트 전체 검증 실패: {}", e.getMessage());
            events.warning(sessionId, "프로젝트 전체 규칙기반 검토 중 문제가 발생했습니다: " + e.getMessage());
            return List.of();
        }
    }

    /**
     * 10. 문서 간 일관성 검사 (HS Code/품목명/수량/총액/통화/원산지).
     *
     * <p>이전에는 문서 텍스트 전체를 LLM에게 넘겨 "문서끼리 서로 비교"하게 했는데, 서류 종류가
     * 늘어나면(현재 최대 10종) 프롬프트가 Bedrock 모델의 입력 토큰 제한을 넘어 매번 실패하는
     * 문제가 있었다. 대신 Step1에서 사용자가 실제로 입력한 값을 "정답지"로 두고, 각 문서의
     * 구조화된 JSON 필드를 코드로 재귀 탐색해 정답과 대조한다 (LLM 호출 없음 -> 문서 개수와
     * 무관하게 항상 동작하고, "어느 쪽이 틀렸는지"도 명확해진다).
     */
    private CrossValidationDto runConsistencyCheck(String sessionId, Project project, List<ProjectDocument> allDocs) {
        Map<String, String> answerKey = buildAnswerKey(project);

        Map<String, Map<String, Object>> documentJsonByType = new LinkedHashMap<>();
        for (ProjectDocument doc : allDocs) {
            if (ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(doc.getDocumentType())) continue;
            Map<String, Object> json = resolveJson(doc);
            if (json != null && !json.isEmpty()) {
                documentJsonByType.put(doc.getDocumentType(), json);
            }
        }

        if (documentJsonByType.size() < 2) {
            events.info(sessionId, "비교할 문서가 2건 미만이라 문서 간 일관성 검사를 건너뜁니다.");
            return CrossValidationDto.builder()
                    .comparedDocuments(new ArrayList<>(documentJsonByType.keySet()))
                    .rows(List.of())
                    .hasMismatch(false)
                    .build();
        }

        events.toolStarted(sessionId, ToolName.CONSISTENCY_VALIDATION.name(), "문서 간 일관성 검사",
                String.format("입력한 정답값을 기준으로 %s 문서를 대조합니다.", documentJsonByType.keySet()));
        CrossValidationDto result = consistencyValidationTool.compareWithAnswerKey(answerKey, documentJsonByType);
        events.toolCompleted(sessionId, ToolName.CONSISTENCY_VALIDATION.name(), "문서 간 일관성 검사",
                result.isHasMismatch() ? "불일치 항목이 발견되었습니다." : "모든 문서가 일치합니다.");
        if (result.isHasMismatch()) {
            for (CrossValidationDto.FieldComparisonRow row : result.getRows()) {
                if (!row.isMatched()) {
                    events.warning(sessionId, String.format("'%s' 항목 불일치: %s", row.getField(), row.getValuesByDocument()));
                }
            }
        }
        return result;
    }

    /** Step1에서 실제로 입력받은 값들 중, 문서 간 대조에 의미가 있는 항목만 모아 "정답지"를 만든다. */
    private Map<String, String> buildAnswerKey(Project project) {
        Map<String, String> answerKey = new LinkedHashMap<>();
        putIfPresent(answerKey, "HS Code", project.getHsCode());
        putIfPresent(answerKey, "품목명", project.getItem());
        putIfPresent(answerKey, "수량", project.getQuantity() != null ? String.valueOf(project.getQuantity()) : null);
        putIfPresent(answerKey, "총액", project.getTotalPrice() != null ? String.valueOf(project.getTotalPrice()) : null);
        putIfPresent(answerKey, "통화", project.getCurrency());
        putIfPresent(answerKey, "원산지", project.getOriginCountry());
        return answerKey;
    }

    private void putIfPresent(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }

    /** 생성 문서의 원본 JSON(구조화된 필드)을 가져온다. 실패하면 null. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveJson(ProjectDocument doc) {
        if (doc.getGeneratedS3Key() == null) return null;
        // Python 경로(docx/pdf 바이너리)는 구조화된 JSON이 없으므로 대조 대상에서 제외한다.
        if (doc.getGeneratedS3Key().endsWith(".docx") || doc.getGeneratedS3Key().endsWith(".pdf")) return null;
        String raw = documentService.getGeneratedContent(doc);
        if (raw == null) return null;
        try {
            Map<String, Object> parsed = objectMapper.readValue(raw, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            Object json = parsed.get("json");
            return json instanceof Map ? (Map<String, Object>) json : null;
        } catch (Exception e) {
            return null;
        }
    }

    // ============================================================
    // 보조 메서드
    // ============================================================

    /**
     * 필드 하나만 고치는 인라인 수정. 생성된 문서(JSON+Markdown)는 JSON의 해당 키를 덮어쓰고
     * Markdown을 표 형태로 재생성한다 (LLM을 다시 호출하지 않아 결과가 예측 가능함).
     * OCR로 읽은 원본 서류는 구조화된 JSON이 없으므로, 텍스트 뒤에 정정 사항을 덧붙인다.
     */
    private void applyFieldEdit(String sessionId, com.customs.ai.dto.workflow.FieldEdit edit) {
        Optional<ProjectDocument> docOpt = documentService.getDocuments(sessionId).stream()
                .filter(d -> d.getDocumentType().equals(edit.getDocumentType()))
                .findFirst();
        if (docOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "수정할 문서를 찾을 수 없습니다: " + edit.getDocumentType());
        }
        ProjectDocument doc = docOpt.get();

        if (doc.getGeneratedS3Key() != null) {
            applyFieldEditToGeneratedDocument(sessionId, doc, edit);
        } else {
            String updatedOcrText = appendCorrectionNote(doc.getOcrResult(), edit);
            storageTool.saveOcrResult(sessionId, doc.getDocumentType(), doc.getFileName(), doc.getFileType(),
                    doc.getS3Key(), updatedOcrText);
        }
    }

    @SuppressWarnings("unchecked")
    private void applyFieldEditToGeneratedDocument(String sessionId, ProjectDocument doc, com.customs.ai.dto.workflow.FieldEdit edit) {
        String raw = documentService.getGeneratedContent(doc);
        try {
            Map<String, Object> parsed = raw != null
                    ? objectMapper.readValue(raw, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {})
                    : new LinkedHashMap<>();
            Object jsonField = parsed.get("json");
            Map<String, Object> documentJson = jsonField instanceof Map
                    ? new LinkedHashMap<>((Map<String, Object>) jsonField) : new LinkedHashMap<>();

            // 생성 문서는 최상위가 하나의 문서종류 키로 감싸인 경우가 있다 (예: {"commercial_invoice": {...}}).
            // 그런 경우 실제 필드는 그 안에 있으므로 내부 맵을 찾아서 수정한다.
            Map<String, Object> target = documentJson;
            String wrapperKey = null;
            if (documentJson.size() == 1) {
                Map.Entry<String, Object> onlyEntry = documentJson.entrySet().iterator().next();
                if (onlyEntry.getValue() instanceof Map) {
                    wrapperKey = onlyEntry.getKey();
                    target = new LinkedHashMap<>((Map<String, Object>) onlyEntry.getValue());
                }
            }

            setFieldValue(target, edit.getField(), edit.getValue());

            if (wrapperKey != null) {
                documentJson.put(wrapperKey, target);
            } else {
                documentJson = target;
            }

            String markdown = renderMarkdownTable(doc.getDocumentType(), wrapperKey != null ? target : documentJson);
            String payload = objectMapper.writeValueAsString(Map.of("json", documentJson, "markdown", markdown));

            String fileName = sessionId + "_" + doc.getDocumentType().trim().toLowerCase().replaceAll("[^a-z0-9가-힣]+", "_") + ".json";
            String s3Key = s3StorageService.uploadGenerated(fileName, payload.getBytes(java.nio.charset.StandardCharsets.UTF_8), "application/json");

            doc.setGeneratedS3Key(s3Key);
            doc.setVersion((doc.getVersion() != null ? doc.getVersion() : 0) + 1);
            doc.setUpdatedAt(java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            documentRepository.save(doc);
        } catch (Exception e) {
            log.warn("[ExportWorkflowOrchestrator] 필드 수정 실패 (documentType={}, field={}): {}",
                    doc.getDocumentType(), edit.getField(), e.getMessage());
            throw new RuntimeException("필드 수정 중 오류가 발생했습니다: " + e.getMessage(), e);
        }
    }

    /**
     * 필드명을 찾아서 값을 덮어쓴다. 이슈 화면에 보이는 필드명(예: "Invoice No.", LLM이 만든
     * 표시용 라벨)과 실제 JSON 키(예: "invoice_no", snake_case)의 표기가 달라서 정확 일치/단순
     * 대소문자 무시로는 못 찾는 경우가 대부분이라, 알파벳/숫자/한글만 남기고 나머지(공백, 점,
     * 밑줄, 괄호 등)를 제거한 뒤 비교하는 방식으로 매칭한다. 그래도 못 찾으면 새 키로 추가한다
     * (완전히 새로운 필드를 요청한 경우에 대한 폴백).
     */
    private void setFieldValue(Map<String, Object> target, String field, String value) {
        if (target.containsKey(field)) {
            target.put(field, value);
            return;
        }
        String normalized = normalizeFieldName(field);
        for (String key : target.keySet()) {
            if (normalizeFieldName(key).equals(normalized)) {
                target.put(key, value);
                return;
            }
        }
        log.warn("[ExportWorkflowOrchestrator] 필드 '{}'와 일치하는 JSON 키를 찾지 못해 새 키로 추가합니다. (기존 키: {})",
                field, target.keySet());
        target.put(field, value);
    }

    private String normalizeFieldName(String name) {
        return name.trim().toLowerCase().replaceAll("[^a-z0-9가-힣]+", "");
    }

    private String renderMarkdownTable(String documentType, Map<String, Object> fields) {
        StringBuilder md = new StringBuilder();
        md.append("# ").append(documentType).append("\n\n");
        md.append("| 항목 | 값 |\n| --- | --- |\n");
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            md.append("| ").append(entry.getKey()).append(" | ")
                    .append(entry.getValue() != null ? entry.getValue() : "").append(" |\n");
        }
        return md.toString();
    }

    private String appendCorrectionNote(String ocrText, com.customs.ai.dto.workflow.FieldEdit edit) {
        String base = ocrText != null ? ocrText : "";
        return base + String.format("%n[사용자 수정] %s: %s", edit.getField(), edit.getValue());
    }

    private void applyDocumentEdit(String sessionId, String documentType, String newContent) {
        Optional<ProjectDocument> docOpt = documentService.getDocuments(sessionId).stream()
                .filter(d -> d.getDocumentType().equals(documentType))
                .findFirst();
        if (docOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "수정할 문서를 찾을 수 없습니다: " + documentType);
        }
        ProjectDocument doc = docOpt.get();
        if (doc.getGeneratedS3Key() != null) {
            documentService.updateGeneratedContent(sessionId, documentType, newContent);
        } else {
            storageTool.saveOcrResult(sessionId, documentType, doc.getFileName(), doc.getFileType(), doc.getS3Key(), newContent);
        }
    }

    /** 검증/비교에 쓸 문서 내용을 결정한다: OCR 텍스트 우선, 없으면 생성 문서의 markdown. */
    private String resolveContent(ProjectDocument doc) {
        if (doc.getOcrResult() != null && !doc.getOcrResult().isBlank()) {
            return doc.getOcrResult();
        }
        if (doc.getGeneratedS3Key() != null) {
            if (isBinaryGeneratedDocument(doc.getGeneratedS3Key())) {
                return "양식에 값이 채워진 문서가 생성되었습니다. 다운로드하여 확인하세요.";
            }
            String raw = documentService.getGeneratedContent(doc);
            if (raw == null) return null;
            try {
                Map<String, Object> parsed = objectMapper.readValue(raw, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                Object markdown = parsed.get("markdown");
                return markdown != null ? markdown.toString() : raw;
            } catch (Exception e) {
                return raw;
            }
        }
        return null;
    }

    private boolean isBinaryGeneratedDocument(String key) {
        String normalized = key.toLowerCase(java.util.Locale.ROOT);
        return normalized.endsWith(".docx") || normalized.endsWith(".pdf");
    }

    /**
     * LLM에게 문서 생성을 요청할 때 넘기는 수출 건 정보. 이전엔 국가/품목/HS Code/수량/금액만
     * 넘겼는데, 그 결과 제조사/원산지/운송정보/수출자·수입자 등 나머지 필드가 항상 빈 값으로
     * 생성되는 문제가 있었다. Project에 저장된 정보를 전부 넘겨서 LLM이 채울 수 있는 필드를
     * 최대한 채우게 한다 (Project에 값이 없는 필드는 여전히 빈 값일 수 있음 - Step1 입력이 필요).
     */
    private Map<String, Object> buildExportContext(Project project) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("case_id", project.getProjectId());
        context.put("title", project.getTitle());
        context.put("export_country", project.getExportCountry());
        context.put("import_country", project.getCountry());
        context.put("item_name", project.getItem());
        context.put("hs_code", project.getHsCode());
        context.put("product_description", project.getProductDescription());
        context.put("quantity", project.getQuantity());
        context.put("unit", project.getUnit());
        context.put("total_price", project.getTotalPrice());
        context.put("currency", project.getCurrency());
        context.put("origin_country", project.getOriginCountry());
        context.put("transport_mode", project.getTransportMode());
        context.put("departure_port", project.getDeparturePort());
        context.put("arrival_port", project.getArrivalPort());
        context.put("exporter_info", parseJsonOrRaw(project.getExporterInfo()));
        context.put("importer_info", parseJsonOrRaw(project.getImporterInfo()));
        return context;
    }

    /** exporter_info/importer_info는 Project에 JSON 문자열로 저장되어 있어, 객체로 풀어서 넘긴다
     *  (그냥 문자열로 넘기면 LLM이 JSON-안의-JSON을 다시 문자열로 감싸버리는 경우가 있어 파싱해서 넘김). */
    @SuppressWarnings("unchecked")
    private Object parseJsonOrRaw(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return json;
        }
    }

    private ReviewResultResponse buildReviewResponse(String sessionId, List<GeneratedDocumentDto> newlyGenerated,
                                                       List<ProjectDocument> allDocs, List<String> stillMissing,
                                                       List<ValidationIssueDto> allIssues, CrossValidationDto crossValidation) {
        List<ValidationIssueDto> errors = allIssues.stream()
                .filter(i -> "high".equalsIgnoreCase(i.getSeverity())).collect(Collectors.toList());
        List<ValidationIssueDto> warnings = allIssues.stream()
                .filter(i -> !"high".equalsIgnoreCase(i.getSeverity())).collect(Collectors.toList());
        List<String> suggestions = allIssues.stream()
                .map(ValidationIssueDto::getSuggestion)
                .filter(s -> s != null && !s.isBlank())
                .distinct().collect(Collectors.toList());

        String summary = String.format("검토 완료: 문서 %d건, 이슈 %d건 (오류 %d건, 경고 %d건)%s",
                allDocs.size(), allIssues.size(), errors.size(), warnings.size(),
                crossValidation.isHasMismatch() ? ", 문서 간 불일치 발견" : "");

        List<com.customs.ai.dto.workflow.WorkflowDocumentView> documentViews = allDocs.stream()
                .filter(d -> !ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(d.getDocumentType()))
                .map(this::toDocumentView)
                .collect(Collectors.toList());

        return ReviewResultResponse.builder()
                .sessionId(sessionId)
                .newlyGeneratedDocuments(newlyGenerated)
                .reviewedDocumentTypes(allDocs.stream().map(ProjectDocument::getDocumentType).collect(Collectors.toList()))
                .stillMissingDocumentTypes(stillMissing)
                .documents(documentViews)
                .errors(errors)
                .warnings(warnings)
                .crossValidation(crossValidation)
                .suggestions(suggestions)
                .summary(summary)
                .build();
    }

    private com.customs.ai.dto.workflow.WorkflowDocumentView toDocumentView(ProjectDocument doc) {
        String display = resolveContent(doc);
        return com.customs.ai.dto.workflow.WorkflowDocumentView.builder()
                .documentType(doc.getDocumentType())
                .displayContent(display != null ? display : "(내용 없음)")
                .source(doc.getSource())
                .version(doc.getVersion())
                .hasOriginalFile(doc.getS3Key() != null)
                .downloadAvailable(doc.getS3Key() != null || doc.getGeneratedS3Key() != null)
                .build();
    }

    /**
     * 실행 없이, DynamoDB에 이미 저장된 문서/검증결과만으로 검토 결과 화면을 재구성한다.
     * 페이지 새로고침이나 목록에서 재방문했을 때 Step2를 다시 실행하지 않고 결과만 다시 보여주기 위함.
     */
    @SuppressWarnings("unchecked")
    public ReviewResultResponse buildReviewFromStoredData(String sessionId) {
        List<ProjectDocument> allDocs = documentService.getDocuments(sessionId);
        List<ValidationIssueDto> allIssues = new ArrayList<>();

        for (ProjectDocument doc : allDocs) {
            if (doc.getValidationResult() == null || doc.getValidationResult().isBlank()) continue;
            try {
                List<Map<String, Object>> legacyIssues = objectMapper.readValue(
                        doc.getValidationResult(), new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
                for (Map<String, Object> legacy : legacyIssues) {
                    allIssues.add(ValidationIssueDto.builder()
                            .severity(String.valueOf(legacy.getOrDefault("severity", "medium")).toLowerCase())
                            .issueType(String.valueOf(legacy.getOrDefault("issue_type", "")))
                            .documentType(doc.getDocumentType())
                            .field(String.valueOf(legacy.getOrDefault("field", "")))
                            .message(String.valueOf(legacy.getOrDefault("message", "")))
                            .regulationReference(String.valueOf(legacy.getOrDefault("evidence", "")))
                            .suggestion(String.valueOf(legacy.getOrDefault("suggestion", "")))
                            .autoFixable(Boolean.TRUE.equals(legacy.get("auto_fixable")))
                            .build());
                }
            } catch (Exception e) {
                log.warn("[ExportWorkflowOrchestrator] 저장된 검증결과 파싱 실패 (documentType={}): {}", doc.getDocumentType(), e.getMessage());
            }
        }

        CrossValidationDto crossValidation = CrossValidationDto.builder()
                .comparedDocuments(allDocs.stream().map(ProjectDocument::getDocumentType).collect(Collectors.toList()))
                .rows(List.of())
                .hasMismatch(false)
                .build();

        // buildReviewResponse가 documentViews도 채워주므로 그대로 재사용.
        return buildReviewResponse(sessionId, List.of(), allDocs, List.of(), allIssues, crossValidation);
    }

    private String normalize(String documentType) {
        return documentType == null ? "" : documentType.trim().toLowerCase().replaceAll("[\\s_-]", "");
    }

    private Project getProjectOrThrow(String sessionId) {
        return projectRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "세션(프로젝트)을 찾을 수 없습니다: " + sessionId));
    }
}
