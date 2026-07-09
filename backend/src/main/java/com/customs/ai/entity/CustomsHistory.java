package com.customs.ai.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "customs_histories")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class CustomsHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "export_case_id", nullable = false)
    private Long exportCaseId;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @Column(name = "cleared_at")
    private LocalDateTime clearedAt;

    @Column(name = "actual_duration_days")
    private Integer actualDurationDays;

    @Column(name = "has_correction_request")
    @Builder.Default
    private Boolean hasCorrectionRequest = false;

    @Column(name = "correction_reason", columnDefinition = "TEXT")
    private String correctionReason;

    @Builder.Default
    private Boolean rejected = false;

    @Column(name = "final_document_path", length = 500)
    private String finalDocumentPath;

    @Column(columnDefinition = "TEXT")
    private String memo;

    @Column(name = "created_at")
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
