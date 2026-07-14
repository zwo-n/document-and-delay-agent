package com.customs.ai.dto.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** ConsistencyValidationTool의 문서 간 비교 결과 (표 형태로 반환하기 위한 구조). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CrossValidationDto {

    /** 비교에 참여한 문서 종류 목록 */
    private List<String> comparedDocuments;

    /** 비교 항목별 결과 행 (표의 한 행 = 필드 하나) */
    @Builder.Default
    private List<FieldComparisonRow> rows = new ArrayList<>();

    /** 불일치가 하나라도 있었는지 */
    private boolean hasMismatch;

    /** 표의 행 하나: 특정 필드(회사명, 수량 등)에 대해 문서별 값이 어떻게 다른지. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FieldComparisonRow {
        /** 비교 항목명 (예: "회사명", "수량", "HS Code") */
        private String field;

        /** 문서 종류 -> 해당 문서에서의 값 */
        private java.util.Map<String, String> valuesByDocument;

        /** 문서 간 값이 일치하는지 */
        private boolean matched;

        /** 불일치 시 설명 */
        private String note;
    }
}
