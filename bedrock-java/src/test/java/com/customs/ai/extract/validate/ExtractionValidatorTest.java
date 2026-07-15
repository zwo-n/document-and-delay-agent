package com.customs.ai.extract.validate;

import com.customs.ai.extract.core.JsonSupport;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtractionValidatorTest {

    @Test
    void missingRequiredTopLevelFieldsAreReported() {
        ObjectNode data = JsonSupport.NODES.objectNode();
        data.put("document_number", "DOC-1");
        // issue_date(required) 누락
        data.put("issuer", "ISSUER");
        // seller_name, buyer_name, currency, total_amount, items 등 누락

        ValidationResult result = ExtractionValidator.validateExtraction("commercial_invoice", data);

        assertFalse(result.isValid());
        assertTrue(result.getMissingFields().contains("issue_date"));
        assertTrue(result.getMissingFields().contains("seller_name"));
        assertTrue(result.getMissingFields().contains("buyer_name"));
        assertTrue(result.getMissingFields().contains("items"));
    }

    @Test
    void nestedArrayItemMissingFieldsUseIndexedPath() {
        ObjectNode data = JsonSupport.NODES.objectNode();
        data.put("document_number", "DOC-1");
        data.put("issue_date", "2026-01-01");
        data.put("invoice_number", "INV-1");
        data.put("invoice_date", "2026-01-01");
        data.put("seller_name", "Seller");
        data.put("buyer_name", "Buyer");
        data.put("currency", "USD");
        data.put("total_amount", 100);

        ArrayNode items = JsonSupport.NODES.arrayNode();
        ObjectNode item = JsonSupport.NODES.objectNode();
        item.put("description", "Widget");
        // quantity(required), amount(required) 누락
        items.add(item);
        data.set("items", items);

        ValidationResult result = ExtractionValidator.validateExtraction("commercial_invoice", data);

        assertFalse(result.isValid());
        assertTrue(result.getMissingFields().contains("items[0].quantity"));
        assertTrue(result.getMissingFields().contains("items[0].amount"));
    }

    @Test
    void fullyPopulatedDataIsValid() {
        ObjectNode data = JsonSupport.NODES.objectNode();
        data.put("document_number", "DOC-1");
        data.put("issue_date", "2026-01-01");
        data.put("invoice_number", "INV-1");
        data.put("invoice_date", "2026-01-01");
        data.put("seller_name", "Seller");
        data.put("buyer_name", "Buyer");
        data.put("currency", "USD");
        data.put("total_amount", 100);

        ArrayNode items = JsonSupport.NODES.arrayNode();
        ObjectNode item = JsonSupport.NODES.objectNode();
        item.put("description", "Widget");
        item.put("quantity", 1);
        item.put("amount", 100);
        items.add(item);
        data.set("items", items);

        ValidationResult result = ExtractionValidator.validateExtraction("commercial_invoice", data);

        assertTrue(result.isValid());
        assertEquals(List.of(), result.getMissingFields());
    }

    @Test
    void nullDataReturnsAllRequiredFieldsAsMissing() {
        ValidationResult result = ExtractionValidator.validateExtraction("commercial_invoice", null);

        assertFalse(result.isValid());
        assertTrue(result.getMissingFields().contains("document_number"));
        assertTrue(result.getMissingFields().contains("issue_date"));
        assertTrue(result.getMissingFields().contains("items"));
    }
}
