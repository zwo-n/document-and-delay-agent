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
import java.util.Optional;
import java.util.Set;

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
        // 기존 AI 추천 항목만 삭제 (사용자가 직접 추가한 항목은 유지)
        repository.deleteByExportCaseIdAndSource(exportCase.getId(), "ai");

        // Provider를 통해 필요 서류 조회
        List<Map<String, Object>> docs = searchProvider.getRequiredDocuments(
                exportCase.getExportCountry(),
                exportCase.getImportCountry(),
                exportCase.getItemName(),
                exportCase.getHsCode() != null ? exportCase.getHsCode() : "");

        // 사용자가 이미 수동으로 추가한 서류 유형은 중복 추천하지 않음
        List<RequiredDocument> existingManual = repository.findByExportCaseId(exportCase.getId());
        Set<String> manualTypes = existingManual.stream()
                .map(RequiredDocument::getDocumentType)
                .collect(java.util.stream.Collectors.toSet());

        List<RequiredDocument> requiredDocs = new ArrayList<>();
        for (Map<String, Object> doc : docs) {
            String docType = (String) doc.get("document_type");
            if (manualTypes.contains(docType)) {
                continue;
            }
            RequiredDocument rd = RequiredDocument.builder()
                    .exportCaseId(exportCase.getId())
                    .documentType(docType)
                    .required((Boolean) doc.getOrDefault("required", true))
                    .reason((String) doc.getOrDefault("reason", ""))
                    .regulationReference((String) doc.getOrDefault("regulation_reference", ""))
                    .source("ai")
                    .build();
            requiredDocs.add(repository.save(rd));
        }

        List<RequiredDocument> all = new ArrayList<>(existingManual);
        all.addAll(requiredDocs);
        return all;
    }

    public List<RequiredDocument> getRequiredDocuments(Long caseId) {
        return repository.findByExportCaseId(caseId);
    }

    @Transactional
    public RequiredDocument addManualDocument(Long caseId, String documentType, Boolean required, String reason) {
        RequiredDocument rd = RequiredDocument.builder()
                .exportCaseId(caseId)
                .documentType(documentType)
                .required(required != null ? required : true)
                .reason(reason != null && !reason.isEmpty() ? reason : "사용자가 직접 추가한 서류")
                .regulationReference("")
                .source("manual")
                .build();
        return repository.save(rd);
    }

    @Transactional
    public boolean deleteRequiredDocument(Long caseId, Long docId) {
        Optional<RequiredDocument> doc = repository.findById(docId);
        if (doc.isPresent() && doc.get().getExportCaseId().equals(caseId)) {
            repository.deleteById(docId);
            return true;
        }
        return false;
    }

    public List<Map<String, Object>> searchRegulations(String importCountry, String itemCategory, String hsCode) {
        return searchProvider.searchRegulations(importCountry, itemCategory, hsCode);
    }
}
