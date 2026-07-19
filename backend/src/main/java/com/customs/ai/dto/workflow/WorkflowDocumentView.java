package com.customs.ai.dto.workflow;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 검토 결과 화면에서 "이 문서 지금 어떻게 생겼는지"를 바로 보여주기 위한 뷰.
 * 이슈만 나열하고 실제 문서 내용을 안 보여주면, 사용자가 필드를 수정해도 반영됐는지
 * 확인할 방법이 없어서 이 필드를 추가했다.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowDocumentView {
    private String documentType;

    /** 생성 문서면 Markdown, 업로드(OCR) 문서면 OCR 텍스트. 사람이 읽을 수 있는 현재 내용. */
    private String displayContent;

    /** AI(생성) 또는 MANUAL(업로드) */
    private String source;

    private Integer version;

    /** true면 원본 파일(S3 original/)이 있어 바이너리 그대로 다운로드 가능, false면 생성된 markdown을 다운로드 */
    private boolean hasOriginalFile;

    /** 원본 또는 생성 파일이 실제로 존재해 다운로드 엔드포인트를 호출할 수 있는지 여부. */
    private boolean downloadAvailable;
}
