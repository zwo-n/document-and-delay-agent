package com.customs.ai.repository;

import com.customs.ai.entity.GeneratedDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface GeneratedDocumentRepository extends JpaRepository<GeneratedDocument, Long> {

    List<GeneratedDocument> findByExportCaseId(Long exportCaseId);

    Optional<GeneratedDocument> findByExportCaseIdAndDocumentType(Long exportCaseId, String documentType);
}
