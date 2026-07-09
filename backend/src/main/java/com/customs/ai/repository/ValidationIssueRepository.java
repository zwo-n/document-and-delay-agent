package com.customs.ai.repository;

import com.customs.ai.entity.ValidationIssue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ValidationIssueRepository extends JpaRepository<ValidationIssue, Long> {

    List<ValidationIssue> findByExportCaseId(Long exportCaseId);

    List<ValidationIssue> findByExportCaseIdAndResolved(Long exportCaseId, Boolean resolved);

    void deleteByExportCaseIdAndResolved(Long exportCaseId, Boolean resolved);
}
