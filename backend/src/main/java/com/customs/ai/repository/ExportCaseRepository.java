package com.customs.ai.repository;

import com.customs.ai.entity.ExportCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExportCaseRepository extends JpaRepository<ExportCase, Long> {

    List<ExportCase> findAllByOrderByCreatedAtDesc();

    @Query("SELECT e FROM ExportCase e WHERE e.status = 'customs_cleared' " +
           "AND (:importCountry IS NULL OR e.importCountry = :importCountry) " +
           "AND (:hsCode IS NULL OR e.hsCode LIKE CONCAT(:hsCode, '%')) " +
           "AND (:itemName IS NULL OR e.itemName LIKE CONCAT('%', :itemName, '%')) " +
           "ORDER BY e.createdAt DESC")
    List<ExportCase> searchTemplates(
            @Param("importCountry") String importCountry,
            @Param("hsCode") String hsCode,
            @Param("itemName") String itemName);
}
