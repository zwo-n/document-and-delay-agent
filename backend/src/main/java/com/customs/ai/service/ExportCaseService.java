package com.customs.ai.service;

import com.customs.ai.entity.ExportCase;
import com.customs.ai.repository.ExportCaseRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ExportCaseService {

    private final ExportCaseRepository repository;

    public ExportCaseService(ExportCaseRepository repository) {
        this.repository = repository;
    }

    public ExportCase create(Map<String, Object> data) {
        ExportCase c = ExportCase.builder()
                .title((String) data.get("title"))
                .exportCountry((String) data.get("export_country"))
                .importCountry((String) data.get("import_country"))
                .itemName((String) data.get("item_name"))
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
                .build();
        return repository.save(c);
    }

    public List<ExportCase> getAll() {
        return repository.findAllByOrderByCreatedAtDesc();
    }

    public Optional<ExportCase> getById(Long id) {
        return repository.findById(id);
    }

    public Optional<ExportCase> update(Long id, Map<String, Object> data) {
        return repository.findById(id).map(c -> {
            if (data.containsKey("title")) c.setTitle((String) data.get("title"));
            if (data.containsKey("export_country")) c.setExportCountry((String) data.get("export_country"));
            if (data.containsKey("import_country")) c.setImportCountry((String) data.get("import_country"));
            if (data.containsKey("item_name")) c.setItemName((String) data.get("item_name"));
            if (data.containsKey("hs_code")) c.setHsCode((String) data.get("hs_code"));
            if (data.containsKey("product_description")) c.setProductDescription((String) data.get("product_description"));
            if (data.containsKey("quantity")) c.setQuantity(toInteger(data.get("quantity")));
            if (data.containsKey("unit")) c.setUnit((String) data.get("unit"));
            if (data.containsKey("total_price")) c.setTotalPrice(toDouble(data.get("total_price")));
            if (data.containsKey("currency")) c.setCurrency((String) data.get("currency"));
            if (data.containsKey("origin_country")) c.setOriginCountry((String) data.get("origin_country"));
            if (data.containsKey("transport_mode")) c.setTransportMode((String) data.get("transport_mode"));
            if (data.containsKey("departure_port")) c.setDeparturePort((String) data.get("departure_port"));
            if (data.containsKey("arrival_port")) c.setArrivalPort((String) data.get("arrival_port"));
            if (data.containsKey("exporter_info")) c.setExporterInfo((String) data.get("exporter_info"));
            if (data.containsKey("importer_info")) c.setImporterInfo((String) data.get("importer_info"));
            if (data.containsKey("notes")) c.setNotes((String) data.get("notes"));
            if (data.containsKey("status")) c.setStatus((String) data.get("status"));
            return repository.save(c);
        });
    }

    public List<ExportCase> searchTemplates(String importCountry, String hsCode, String itemName) {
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
