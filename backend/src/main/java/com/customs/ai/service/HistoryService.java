package com.customs.ai.service;

import com.customs.ai.model.Project;
import com.customs.ai.repository.ProjectRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;

/**
 * 통관 결과 기록 서비스.
 * 스펙에는 별도 History 테이블이 없으므로, 통관 결과 필드
 * (has_correction_request, actual_duration_days, rejected, memo 등)를
 * Projects 테이블의 해당 프로젝트 아이템에 직접 저장한다.
 * country_item GSI가 있어 "과거 유사 건 검색"은 Projects 테이블 조회로 대체된다.
 */
@Service
public class HistoryService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final ProjectRepository projectRepository;

    public HistoryService(ProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
    }

    public Optional<Project> recordOutcome(String projectId, Map<String, Object> data) {
        return projectRepository.findById(projectId).map(p -> {
            p.setSubmittedAt((String) data.get("submitted_at"));
            p.setClearedAt((String) data.get("cleared_at"));
            p.setActualDurationDays(toInteger(data.get("actual_duration_days")));
            p.setHasCorrectionRequest(toBoolean(data.get("has_correction_request")));
            p.setCorrectionReason((String) data.get("correction_reason"));
            p.setRejected(toBoolean(data.get("rejected")));
            p.setMemo((String) data.get("memo"));
            p.setStatus("customs_cleared");
            p.setUpdatedAt(LocalDateTime.now().format(TS));
            return projectRepository.save(p);
        });
    }

    public Optional<Project> getOutcome(String projectId) {
        return projectRepository.findById(projectId)
                .filter(p -> p.getSubmittedAt() != null || p.getClearedAt() != null
                        || Boolean.TRUE.equals(p.getHasCorrectionRequest()));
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
