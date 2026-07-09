package com.customs.ai.repository;

import com.customs.ai.entity.CustomsHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CustomsHistoryRepository extends JpaRepository<CustomsHistory, Long> {

    Optional<CustomsHistory> findByExportCaseId(Long exportCaseId);

    @Query("SELECT ch FROM CustomsHistory ch JOIN ExportCase e ON ch.exportCaseId = e.id " +
           "WHERE e.importCountry = :importCountry " +
           "AND (:hsPrefix IS NULL OR e.hsCode LIKE CONCAT(:hsPrefix, '%')) " +
           "AND ch.hasCorrectionRequest = true " +
           "ORDER BY ch.createdAt DESC")
    List<CustomsHistory> findSimilarWithCorrections(
            @Param("importCountry") String importCountry,
            @Param("hsPrefix") String hsPrefix);
}
