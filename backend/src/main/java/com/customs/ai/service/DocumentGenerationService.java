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

    /**
     * 필요 서류 목록의 특정 항목 하나를 생성 (행별 "서류 생성" 버튼용).
     * documentType은 정규화하여 저장/조회하므로 "Commercial Invoice", "commercial_invoice" 등
     * 표기가 달라도 동일 서류로 매칭된다.
     */
    public GeneratedDocument generateSingleDocument(ExportCase exportCase, String documentType) {
        String normalizedType = normalizeDocType(documentType);
        Map<String, Object> context = buildContext(exportCase);
        String content = aiProvider.generateDocument(normalizedType, context);

        Optional<GeneratedDocument> existing = repository.findByExportCaseIdAndDocumentType(
                exportCase.getId(), normalizedType);

        if (existing.isPresent()) {
            GeneratedDocument doc = existing.get();
            doc.setContent(content);
            doc.setVersion(doc.getVersion() + 1);
            return repository.save(doc);
        }

        GeneratedDocument doc = GeneratedDocument.builder()
                .exportCaseId(exportCase.getId())
                .documentType(normalizedType)
                .content(content)
                .version(1)
                .build();
        return repository.save(doc);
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

    /**
     * 서류 유형 문자열을 표기 방식과 무관하게 비교/저장 가능한 키로 정규화.
     * 예) "Commercial Invoice" -> "commercial_invoice"
     */
    public static String normalizeDocType(String type) {
        if (type == null) return "";
        String normalized = type.trim().toLowerCase()
                .replaceAll("[^a-z0-9가-힣]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        return normalized.isEmpty() ? type : normalized;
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
