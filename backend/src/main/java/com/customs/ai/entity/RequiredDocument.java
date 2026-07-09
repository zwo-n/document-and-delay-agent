package com.customs.ai.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "required_documents")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class RequiredDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "export_case_id", nullable = false)
    private Long exportCaseId;

    @Column(name = "document_type", nullable = false, length = 100)
    private String documentType;

    @Builder.Default
    private Boolean required = true;

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Column(name = "regulation_reference", columnDefinition = "TEXT")
    private String regulationReference;

    /** 이 항목의 출처: "ai" (AI 추천) 또는 "manual" (사용자 직접 추가) */
    @Column(length = 20)
    @Builder.Default
    private String source = "ai";
}
