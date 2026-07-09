package com.customs.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class ExportCaseUpdateRequest {
    private String title;

    @JsonProperty("export_country")
    private String exportCountry;

    @JsonProperty("import_country")
    private String importCountry;

    @JsonProperty("item_name")
    private String itemName;

    @JsonProperty("hs_code")
    private String hsCode;

    @JsonProperty("product_description")
    private String productDescription;

    private Integer quantity;
    private String unit;

    @JsonProperty("total_price")
    private Double totalPrice;

    private String currency;

    @JsonProperty("origin_country")
    private String originCountry;

    @JsonProperty("transport_mode")
    private String transportMode;

    @JsonProperty("departure_port")
    private String departurePort;

    @JsonProperty("arrival_port")
    private String arrivalPort;

    @JsonProperty("exporter_info")
    private String exporterInfo;

    @JsonProperty("importer_info")
    private String importerInfo;

    private String notes;
    private String status;
}
