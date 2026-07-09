package com.customs.ai.service;

import com.customs.ai.entity.ExportCase;
import com.customs.ai.entity.GeneratedDocument;
import com.customs.ai.provider.AIProvider;
import com.customs.ai.repository.GeneratedDocumentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class DocumentGenerationService {

    private final AIProvider aiProvider;
    private final GeneratedDocumentRepository repository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DocumentGenerationService(AIProvider aiProvider, GeneratedDocumentRepository repository) {
        this.aiProvider = aiProvider;
        this.repository = repository;
    }

    public List<GeneratedDocument> generateDocuments(ExportCase exportCase) {
        List<String> documentTypes = List.of("commercial_invoice", "packing_list");

        Map<String, Object> context = buildContext(exportCase);

        List<GeneratedDocument> generated = new ArrayList<>();
        for (String docType : documentTypes) {
            String content = aiProvider.generateDocument(docType, context);

            Optional<GeneratedDocument> existing = repository.findByExportCaseIdAndDocumentType(
                    exportCase.getId(), docType);

            if (existing.isPresent()) {
                GeneratedDocument doc = existing.get();
                doc.setContent(content);
                doc.setVersion(doc.getVersion() + 1);
                generated.add(repository.save(doc));
            } else {
                GeneratedDocument doc = GeneratedDocument.builder()
                        .exportCaseId(exportCase.getId())
                        .documentType(docType)
                        .content(content)
                        .version(1)
                        .build();
                generated.add(repository.save(doc));
            }
        }
        return generated;
    }

    public List<GeneratedDocument> getDocuments(Long caseId) {
        return repository.findByExportCaseId(caseId);
    }

    public Optional<GeneratedDocument> updateDocument(Long docId, String content) {
        return repository.findById(docId).map(doc -> {
            doc.setContent(content);
            doc.setVersion(doc.getVersion() + 1);
            return repository.save(doc);
        });
    }

    private Map<String, Object> buildContext(ExportCase c) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("case_id", String.valueOf(c.getId()));
        context.put("title", c.getTitle());
        context.put("export_country", c.getExportCountry());
        context.put("import_country", c.getImportCountry());
        context.put("item_name", c.getItemName());
        context.put("hs_code", c.getHsCode() != null ? c.getHsCode() : "");
        context.put("product_description", c.getProductDescription() != null ? c.getProductDescription() : "");
        context.put("quantity", c.getQuantity() != null ? c.getQuantity() : 0);
        context.put("unit", c.getUnit() != null ? c.getUnit() : "");
        context.put("total_price", c.getTotalPrice() != null ? c.getTotalPrice() : 0);
        context.put("currency", c.getCurrency() != null ? c.getCurrency() : "USD");
        context.put("origin_country", c.getOriginCountry() != null ? c.getOriginCountry() : "");
        context.put("transport_mode", c.getTransportMode() != null ? c.getTransportMode() : "");
        context.put("departure_port", c.getDeparturePort() != null ? c.getDeparturePort() : "");
        context.put("arrival_port", c.getArrivalPort() != null ? c.getArrivalPort() : "");
        context.put("created_at", c.getCreatedAt() != null
                ? c.getCreatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE) : "");

        // Parse JSON strings for exporter/importer info
        context.put("exporter_info", parseJson(c.getExporterInfo()));
        context.put("importer_info", parseJson(c.getImporterInfo()));

        return context;
    }

    private Object parseJson(String json) {
        if (json == null || json.isEmpty()) return new HashMap<>();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return new HashMap<>();
        }
    }
}
