package com.customs.ai.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "export_cases")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class ExportCase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "export_country", nullable = false, length = 100)
    private String exportCountry;

    @Column(name = "import_country", nullable = false, length = 100)
    private String importCountry;

    @Column(name = "item_name", nullable = false, length = 200)
    private String itemName;

    @Column(name = "hs_code", length = 20)
    private String hsCode;

    @Column(name = "product_description", columnDefinition = "TEXT")
    private String productDescription;

    private Integer quantity;

    @Column(length = 50)
    private String unit;

    @Column(name = "total_price")
    private Double totalPrice;

    @Column(length = 10)
    private String currency;

    @Column(name = "origin_country", length = 100)
    private String originCountry;

    @Column(name = "transport_mode", length = 50)
    private String transportMode;

    @Column(name = "departure_port", length = 100)
    private String departurePort;

    @Column(name = "arrival_port", length = 100)
    private String arrivalPort;

    @Column(name = "exporter_info", columnDefinition = "TEXT")
    private String exporterInfo;

    @Column(name = "importer_info", columnDefinition = "TEXT")
    private String importerInfo;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(length = 50)
    @Builder.Default
    private String status = "draft";

    @Column(name = "created_at")
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at")
    @Builder.Default
    private LocalDateTime updatedAt = LocalDateTime.now();

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
