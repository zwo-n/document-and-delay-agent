package com.customs.ai.provider.impl;

import com.customs.ai.provider.OCRProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.List;

/**
 * Mock OCR Provider - 로컬 개발/데모용
 * 실제 배포 시 BedrockConverseOCRProvider로 교체.
 */
@Component
@ConditionalOnProperty(name = "ocr.provider", havingValue = "mock", matchIfMissing = true)
public class MockOCRProvider implements OCRProvider {

    @Override
    public String extractText(String filePath, String fileType) {
        return "[Mock OCR Result for: " + filePath + "]\n\n"
                + "COMMERCIAL INVOICE\n"
                + "Invoice No: INV-2026-001\n"
                + "Date: 2026-01-15\n\n"
                + "Exporter: ABC Trading Co., Ltd.\n"
                + "123 Export Street, Seoul, Korea\n\n"
                + "Importer: XYZ Import Inc.\n"
                + "456 Import Avenue, Tokyo, Japan\n\n"
                + "Item: Cosmetic Cream (Moisturizing)\n"
                + "HS Code: 3304.99\n"
                + "Quantity: 1000 units\n"
                + "Unit Price: USD 15.00\n"
                + "Total: USD 15,000.00\n"
                + "Origin: Republic of Korea\n";
    }

    @Override
    public Map<String, Object> extractStructuredData(String filePath, String fileType) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("invoice_number", "INV-2026-001");
        fields.put("date", "2026-01-15");
        fields.put("exporter_name", "ABC Trading Co., Ltd.");
        fields.put("importer_name", "XYZ Import Inc.");
        fields.put("item_name", "Cosmetic Cream (Moisturizing)");
        fields.put("hs_code", "3304.99");
        fields.put("quantity", 1000);
        fields.put("unit_price", 15.00);
        fields.put("total_price", 15000.00);
        fields.put("currency", "USD");
        fields.put("origin_country", "Republic of Korea");

        Map<String, Object> result = new HashMap<>();
        result.put("document_type", "commercial_invoice");
        result.put("fields", fields);
        result.put("tables", List.of());
        result.put("confidence", 0.92);
        return result;
    }
}
