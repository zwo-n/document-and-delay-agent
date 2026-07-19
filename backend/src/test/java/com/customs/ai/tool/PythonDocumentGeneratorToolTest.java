package com.customs.ai.tool;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PythonDocumentGeneratorToolTest {

    @Test
    void supportsAllRegisteredDocumentFillersAndDisplayNames() {
        PythonDocumentGeneratorTool tool = new PythonDocumentGeneratorTool(null);

        List<String> supportedNames = List.of(
                "Commercial Invoice",
                "Packing List",
                "간이수출신고서",
                "수출신고서, 수출신고필증",
                "가격신고서",
                "관세감면신청서",
                "국내제조(포괄)확인서",
                "선하증권(Bill of Lading)"
        );

        supportedNames.forEach(name -> assertTrue(tool.supports(name), name));
    }
}
