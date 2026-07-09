package com.customs.ai.service;

import com.customs.ai.entity.ExportCase;
import com.customs.ai.entity.RequiredDocument;
import com.customs.ai.provider.RegulationSearchProvider;
import com.customs.ai.repository.RequiredDocumentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class RegulationSearchService {

    private final RegulationSearchProvider searchProvider;
    private final RequiredDocumentRepository repository;

    public RegulationSearchService(RegulationSearchProvider searchProvider, RequiredDocumentRepository repository) {
        this.searchProvider = searchProvider;
        this.repository = repository;
    }

    @Transactional
    public List<RequiredDocument> recommendDocuments(ExportCase exportCase) {
        // 기존 추천 삭제
        repository.deleteByExportCaseId(exportCase.getId());

        // Provider를 통해 필요 서류 조회
        List<Map<String, Object>> docs = searchProvider.getRequiredDocuments(
                exportCase.getExportCountry(),
                exportCase.getImportCountry(),
                exportCase.getItemName(),
                exportCase.getHsCode() != null ? exportCase.getHsCode() : "");

        List<RequiredDocument> requiredDocs = new ArrayList<>();
        for (Map<String, Object> doc : docs) {
            RequiredDocument rd = RequiredDocument.builder()
                    .exportCaseId(exportCase.getId())
                    .documentType((String) doc.get("document_type"))
                    .required((Boolean) doc.getOrDefault("required", true))
                    .reason((String) doc.getOrDefault("reason", ""))
                    .regulationReference((String) doc.getOrDefault("regulation_reference", ""))
                    .build();
            requiredDocs.add(repository.save(rd));
        }

        return requiredDocs;
    }

    public List<RequiredDocument> getRequiredDocuments(Long caseId) {
        return repository.findByExportCaseId(caseId);
    }

    public List<Map<String, Object>> searchRegulations(String importCountry, String itemCategory, String hsCode) {
        return searchProvider.searchRegulations(importCountry, itemCategory, hsCode);
    }
}
