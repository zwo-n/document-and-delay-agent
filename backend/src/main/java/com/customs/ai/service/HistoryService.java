package com.customs.ai.service;

import com.customs.ai.entity.CustomsHistory;
import com.customs.ai.entity.ExportCase;
import com.customs.ai.repository.CustomsHistoryRepository;
import com.customs.ai.repository.ExportCaseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

@Service
public class HistoryService {

    private final CustomsHistoryRepository historyRepository;
    private final ExportCaseRepository caseRepository;

    public HistoryService(CustomsHistoryRepository historyRepository, ExportCaseRepository caseRepository) {
        this.historyRepository = historyRepository;
        this.caseRepository = caseRepository;
    }

    @Transactional
    public CustomsHistory create(Long caseId, Map<String, Object> data) {
        CustomsHistory history = CustomsHistory.builder()
                .exportCaseId(caseId)
                .submittedAt(parseDateTime((String) data.get("submitted_at")))
                .clearedAt(parseDateTime((String) data.get("cleared_at")))
                .actualDurationDays(toInteger(data.get("actual_duration_days")))
                .hasCorrectionRequest(toBoolean(data.get("has_correction_request")))
                .correctionReason((String) data.get("correction_reason"))
                .rejected(toBoolean(data.get("rejected")))
                .finalDocumentPath((String) data.get("final_document_path"))
                .memo((String) data.get("memo"))
                .build();

        // 수출 건 상태 업데이트
        caseRepository.findById(caseId).ifPresent(c -> {
            c.setStatus("customs_cleared");
            caseRepository.save(c);
        });

        return historyRepository.save(history);
    }

    public Optional<CustomsHistory> getByCase(Long caseId) {
        return historyRepository.findByExportCaseId(caseId);
    }

    private LocalDateTime parseDateTime(String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            return LocalDateTime.parse(value);
        } catch (Exception e) {
            try {
                return LocalDateTime.parse(value + "T00:00:00");
            } catch (Exception e2) {
                return null;
            }
        }
    }

    private Integer toInteger(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).intValue();
        try { return Integer.parseInt(value.toString()); } catch (Exception e) { return null; }
    }

    private boolean toBoolean(Object value) {
        if (value == null) return false;
        if (value instanceof Boolean) return (Boolean) value;
        return Boolean.parseBoolean(value.toString());
    }
}
