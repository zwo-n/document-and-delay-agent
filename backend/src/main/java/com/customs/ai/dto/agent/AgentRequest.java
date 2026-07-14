package com.customs.ai.dto.agent;

import lombok.Data;

import java.util.List;

/**
 * Document Agent에 보내는 사용자 요청.
 * message는 자유 형식 자연어("Invoice 만들어줘", "이 파일 검토해줘" 등)이며,
 * 나머지 필드는 Tool 실행에 필요한 구조화된 컨텍스트를 보조로 전달한다.
 */
@Data
public class AgentRequest {

    /** 사용자의 자연어 요청. Agent가 이 메시지를 보고 Tool을 선택한다. */
    private String message;

    /** 연관된 프로젝트 ID (선택). 문서 생성/검증 시 Project 정보를 함께 참조한다. */
    private String projectId;

    /** 국가 (Document Generation 등에서 명시적으로 지정할 때 사용) */
    private String country;

    /** 품목 */
    private String item;

    /** HS Code (선택) */
    private String hsCode;

    /** 문서 종류 (예: "Commercial Invoice") */
    private String documentType;

    /** Validation/Consistency 대상 문서 유형 목록 (예: ["Commercial Invoice", "Packing List"]) */
    private List<String> targetDocumentTypes;
}
