package com.customs.ai.extract.schema;

/**
 * 문서 스키마의 단일 필드 스펙.
 *
 * <p>Python의 schemas.py 에서 필드 스펙 dict
 * {@code {"type": ..., "required": ..., "description": ..., "item_schema": ...}}
 * 에 대응한다. {@code item_schema}는 type이 "array"인 경우에만 값을 가진다.
 */
public final class FieldSchema {

    private final String type;
    private final boolean required;
    private final String description;
    private final DocSchema itemSchema;

    public FieldSchema(String type, boolean required, String description) {
        this(type, required, description, null);
    }

    public FieldSchema(String type, boolean required, String description, DocSchema itemSchema) {
        this.type = type;
        this.required = required;
        this.description = description;
        this.itemSchema = itemSchema;
    }

    public String getType() {
        return type;
    }

    public boolean isRequired() {
        return required;
    }

    public String getDescription() {
        return description;
    }

    /** type이 "array"인 필드의 배열 원소 스키마. array가 아니면 null. */
    public DocSchema getItemSchema() {
        return itemSchema;
    }

    /** 이 필드 스펙(및 item_schema)을 재귀적으로 깊은 복사한다. */
    public FieldSchema deepCopy() {
        DocSchema copiedItemSchema = itemSchema != null ? itemSchema.deepCopy() : null;
        return new FieldSchema(type, required, description, copiedItemSchema);
    }
}
