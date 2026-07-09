package com.customs.ai.repository;

import com.customs.ai.entity.RequiredDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RequiredDocumentRepository extends JpaRepository<RequiredDocument, Long> {

    List<RequiredDocument> findByExportCaseId(Long exportCaseId);

    void deleteByExportCaseId(Long exportCaseId);

    void deleteByExportCaseIdAndSource(Long exportCaseId, String source);
}
