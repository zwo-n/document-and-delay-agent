package com.customs.ai.extract.schema;

/**
 * 문서 타입 하나에 대한 메타 정보.
 *
 * <p>Python의 {@code DOCUMENT_SCHEMAS[doc_type] = {"label": ..., "description": ..., "schema": ...}}
 * dict에 대응한다.
 */
public final class DocumentTypeInfo {

    private final String label;
    private final String description;
    private final DocSchema schema;

    public DocumentTypeInfo(String label, String description, DocSchema schema) {
        this.label = label;
        this.description = description;
        this.schema = schema;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public DocSchema getSchema() {
        return schema;
    }
}
