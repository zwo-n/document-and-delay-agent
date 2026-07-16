package com.customs.ai.controller;

import com.customs.ai.dto.agent.AgentRequest;
import com.customs.ai.dto.agent.AgentResponse;
import com.customs.ai.service.DocumentAgentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * [LEGACY] Document Agent API - 구 frontend(project/frontend) 전용.
 *
 * <p><b>새 frontend-agent는 이 API를 호출하지 않는다.</b> frontend-agent의 메인
 * 워크플로우는 {@link ExportWorkflowController}({@code /api/workflow/sessions/**})만 사용한다.
 * 이 엔드포인트는 구 frontend가 아직 이 API로 문서생성/검토 버튼을 연결해 쓰고 있어
 * 즉시 제거하지 않았을 뿐, 새 구조에서는 legacy 경로로만 취급한다. 새 기능은 이 컨트롤러에
 * 추가하지 말고 {@link ExportWorkflowController} 또는 {@link AgentToolsController}
 * (Bedrock Agent Action Group adapter)에 추가해야 한다.
 *
 * <p>사용자의 자연어 요청 하나로 문서 생성/OCR/검증/정합성검증을 모두 처리하는
 * 단일 진입점이다. 파일이 없는 요청은 {@code /api/agent/document}로,
 * 파일이 첨부된 요청(검토 요청 등)은 {@code /api/agent/document/upload}로 보낸다.
 */
@RestController
@RequestMapping("/api/agent/document")
public class DocumentAgentController {

    private static final Logger log = LoggerFactory.getLogger(DocumentAgentController.class);

    private final DocumentAgentService documentAgentService;

    public DocumentAgentController(DocumentAgentService documentAgentService) {
        this.documentAgentService = documentAgentService;
    }

    /** 파일 없는 요청: 문서 생성, 여러 문서 비교, 규정 문의 등. */
    @PostMapping
    public AgentResponse handle(@RequestBody AgentRequest request) {
        log.info("[DocumentAgentController] 요청 수신: message='{}', projectId={}",
                request.getMessage(), request.getProjectId());
        return documentAgentService.handle(request);
    }

    /** 파일이 첨부된 요청: "이 파일 검토해줘" 등. message/projectId/documentType은 일반 폼 필드로 받는다. */
    @PostMapping("/upload")
    public AgentResponse handleWithFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "message", required = false) String message,
            @RequestParam(value = "projectId", required = false) String projectId,
            @RequestParam(value = "documentType", required = false) String documentType) throws IOException {

        AgentRequest request = new AgentRequest();
        request.setMessage(message != null ? message : "이 파일을 검토해줘");
        request.setProjectId(projectId);
        request.setDocumentType(documentType);

        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unknown";
        log.info("[DocumentAgentController] 파일 첨부 요청 수신: file={}, projectId={}", fileName, projectId);

        return documentAgentService.handleWithFile(request, fileName, file.getContentType(), file.getBytes());
    }
}
