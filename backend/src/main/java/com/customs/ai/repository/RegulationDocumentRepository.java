package com.customs.ai.repository;

import com.customs.ai.entity.RegulationDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RegulationDocumentRepository extends JpaRepository<RegulationDocument, Long> {
}
