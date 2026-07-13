package com.customs.ai.service;

import com.customs.ai.model.Project;
import com.customs.ai.repository.ProjectRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * DynamoDB Projects 테이블 기반 서비스.
 * 기존 JPA ExportCaseService를 대체한다. project_id는 UUID 문자열로 발급한다.
 */
@Service
public class ProjectService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final ProjectRepository repository;

    public ProjectService(ProjectRepository repository) {
        this.repository = repository;
    }

    public Project create(Map<String, Object> data) {
        String now = LocalDateTime.now().format(TS);
        String country = (String) data.get("import_country");
        String item = (String) data.get("item_name");

        Project project = Project.builder()
                .projectId(UUID.randomUUID().toString())
                .title((String) data.get("title"))
                .exportCountry((String) data.get("export_country"))
                .country(country)
                .item(item)
                .hsCode((String) data.get("hs_code"))
                .productDescription((String) data.get("product_description"))
                .quantity(toInteger(data.get("quantity")))
                .unit((String) data.get("unit"))
                .totalPrice(toDouble(data.get("total_price")))
                .currency((String) data.getOrDefault("currency", "USD"))
                .originCountry((String) data.get("origin_country"))
                .transportMode((String) data.get("transport_mode"))
                .departurePort((String) data.get("departure_port"))
                .arrivalPort((String) data.get("arrival_port"))
                .exporterInfo((String) data.get("exporter_info"))
                .importerInfo((String) data.get("importer_info"))
                .notes((String) data.get("notes"))
                .status("draft")
                .createdAt(now)
                .updatedAt(now)
                .build();
        project.syncCountryItem();
        return repository.save(project);
    }

    public List<Project> getAll() {
        return repository.findAllOrderByCreatedAtDesc();
    }

    public Optional<Project> getById(String projectId) {
        return repository.findById(projectId);
    }

    public Optional<Project> update(String projectId, Map<String, Object> data) {
        return repository.findById(projectId).map(p -> {
            if (data.containsKey("title")) p.setTitle((String) data.get("title"));
            if (data.containsKey("export_country")) p.setExportCountry((String) data.get("export_country"));
            if (data.containsKey("import_country")) p.setCountry((String) data.get("import_country"));
            if (data.containsKey("item_name")) p.setItem((String) data.get("item_name"));
            if (data.containsKey("hs_code")) p.setHsCode((String) data.get("hs_code"));
            if (data.containsKey("product_description")) p.setProductDescription((String) data.get("product_description"));
            if (data.containsKey("quantity")) p.setQuantity(toInteger(data.get("quantity")));
            if (data.containsKey("unit")) p.setUnit((String) data.get("unit"));
            if (data.containsKey("total_price")) p.setTotalPrice(toDouble(data.get("total_price")));
            if (data.containsKey("currency")) p.setCurrency((String) data.get("currency"));
            if (data.containsKey("origin_country")) p.setOriginCountry((String) data.get("origin_country"));
            if (data.containsKey("transport_mode")) p.setTransportMode((String) data.get("transport_mode"));
            if (data.containsKey("departure_port")) p.setDeparturePort((String) data.get("departure_port"));
            if (data.containsKey("arrival_port")) p.setArrivalPort((String) data.get("arrival_port"));
            if (data.containsKey("exporter_info")) p.setExporterInfo((String) data.get("exporter_info"));
            if (data.containsKey("importer_info")) p.setImporterInfo((String) data.get("importer_info"));
            if (data.containsKey("notes")) p.setNotes((String) data.get("notes"));
            if (data.containsKey("status")) p.setStatus((String) data.get("status"));
            p.syncCountryItem();
            p.setUpdatedAt(LocalDateTime.now().format(TS));
            return repository.save(p);
        });
    }

    public List<Project> searchTemplates(String importCountry, String hsCode, String itemName) {
        String hsPrefix = (hsCode != null && hsCode.length() >= 4) ? hsCode.substring(0, 4) : hsCode;
        return repository.searchTemplates(importCountry, hsPrefix, itemName);
    }

    private Integer toInteger(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).intValue();
        try { return Integer.parseInt(value.toString()); } catch (Exception e) { return null; }
    }

    private Double toDouble(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).doubleValue();
        try { return Double.parseDouble(value.toString()); } catch (Exception e) { return null; }
    }
}
