package com.customs.ai.extract.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/** 프로젝트 전역에서 공유하는 Jackson ObjectMapper/노드 팩토리. */
public final class JsonSupport {

    public static final ObjectMapper MAPPER = new ObjectMapper();
    public static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private JsonSupport() {
    }
}
