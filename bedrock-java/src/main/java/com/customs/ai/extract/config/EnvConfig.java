package com.customs.ai.extract.config;

import java.util.Map;

/**
 * 환경설정 헬퍼. Python bedrock/extractor.py의
 * {@code is_mock_mode()} / {@code get_model_id()} / {@code get_region()}에 대응한다.
 *
 * <p>조회 우선순위: 실제 OS 환경변수(System.getenv()) &gt; .env 파일 &gt; 기본값.
 */
public final class EnvConfig {

    public static final String DEFAULT_MODEL_ID = "anthropic.claude-3-5-sonnet-20241022-v2:0";
    private static final String DEFAULT_REGION = "us-east-1";

    private static final Map<String, String> DOT_ENV = DotEnvLoader.loadFromCurrentDirectory();

    private EnvConfig() {
    }

    /** key에 해당하는 값을 System 환경변수 -> .env -> defaultValue 순으로 조회한다. */
    public static String get(String key, String defaultValue) {
        String value = System.getenv(key);
        if (value != null) {
            return value;
        }
        value = DOT_ENV.get(key);
        if (value != null) {
            return value;
        }
        return defaultValue;
    }

    /** 환경변수 USE_MOCK 값을 읽어 Mock 모드 여부를 반환한다. 기본값은 true (안전한 기본값). */
    public static boolean isMockMode() {
        String value = get("USE_MOCK", "true").strip().toLowerCase();
        return value.equals("1") || value.equals("true") || value.equals("yes") || value.equals("y");
    }

    public static String getModelId() {
        return get("BEDROCK_MODEL_ID", DEFAULT_MODEL_ID);
    }

    public static String getRegion() {
        return get("AWS_REGION", DEFAULT_REGION);
    }
}
