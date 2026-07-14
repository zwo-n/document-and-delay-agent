package com.customs.ai.extract.schema;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 문서 타입 하나의 전체 필드 스키마.
 *
 * <p>Python의 {@code DocSchema = Dict[str, FieldSchema]} 타입 별칭에 대응한다.
 * 필드 순서를 프롬프트 출력 순서와 동일하게 유지하기 위해 LinkedHashMap을 사용한다.
 */
public final class DocSchema extends LinkedHashMap<String, FieldSchema> {

    public DocSchema() {
        super();
    }

    /** BASE_SCHEMA를 복사한 뒤 문서별 고유 필드로 확장할 때 사용하는 깊은 복사. */
    public DocSchema deepCopy() {
        DocSchema copy = new DocSchema();
        for (Map.Entry<String, FieldSchema> entry : this.entrySet()) {
            copy.put(entry.getKey(), entry.getValue().deepCopy());
        }
        return copy;
    }
}
