package com.customs.ai.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "validation_issues")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class ValidationIssue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "export_case_id", nullable = false)
    private Long exportCaseId;

    @Column(name = "document_id")
    private Long documentId;

    @Column(nullable = false, length = 20)
    private String severity;

    @Column(name = "issue_type", nullable = false, length = 100)
    private String issueType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(columnDefinition = "TEXT")
    private String evidence;

    @Column(columnDefinition = "TEXT")
    private String suggestion;

    @Column(name = "auto_fixable")
    @Builder.Default
    private Boolean autoFixable = false;

    @Builder.Default
    private Boolean resolved = false;
}
