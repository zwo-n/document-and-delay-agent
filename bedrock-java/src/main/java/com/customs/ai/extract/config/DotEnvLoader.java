package com.customs.ai.extract.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 프로젝트 루트의 {@code .env} 파일을 읽어 KEY=VALUE 쌍을 로드하는 최소 구현.
 *
 * <p>Python 쪽 extractor.py는 python-dotenv의 {@code load_dotenv()}를 사용해
 * 현재 작업 디렉터리부터 상위 디렉터리로 올라가며 {@code .env} 파일을 찾는다.
 * 이 클래스는 그 동작을 단순화해서, 지정된 시작 디렉터리부터 최대 depth 만큼
 * 상위 디렉터리로 올라가며 {@code .env} 파일을 탐색한다.
 *
 * <p>이미 설정된 실제 OS 환경변수(System.getenv())가 있는 키는 이 값으로
 * 덮어쓰지 않는다 (python-dotenv의 기본 동작인 override=False와 동일).
 * 이 클래스 자체는 파일 파싱만 담당하며, 우선순위 처리는 {@link EnvConfig}에서 한다.
 */
final class DotEnvLoader {

    private static final int MAX_SEARCH_DEPTH = 6;

    private DotEnvLoader() {
    }

    /** 현재 작업 디렉터리부터 상위로 올라가며 .env 파일을 찾아 파싱한 결과를 반환한다. */
    static Map<String, String> loadFromCurrentDirectory() {
        Path dir = Path.of("").toAbsolutePath();
        for (int i = 0; i < MAX_SEARCH_DEPTH && dir != null; i++) {
            Path candidate = dir.resolve(".env");
            if (Files.isRegularFile(candidate)) {
                return parse(candidate);
            }
            dir = dir.getParent();
        }
        return Map.of();
    }

    private static Map<String, String> parse(Path envFile) {
        Map<String, String> values = new LinkedHashMap<>();
        try {
            for (String rawLine : Files.readAllLines(envFile)) {
                String line = rawLine.strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq < 0) {
                    continue;
                }
                String key = line.substring(0, eq).strip();
                String value = line.substring(eq + 1).strip();
                // 값이 인용부호로 감싸져 있으면 제거 (KEY="value", KEY='value')
                if (value.length() >= 2
                        && ((value.startsWith("\"") && value.endsWith("\""))
                                || (value.startsWith("'") && value.endsWith("'")))) {
                    value = value.substring(1, value.length() - 1);
                }
                if (!key.isEmpty()) {
                    values.put(key, value);
                }
            }
        } catch (IOException e) {
            // .env 파일을 읽지 못해도 애플리케이션 동작 자체는 계속되어야 한다
            // (python-dotenv가 파일이 없을 때 조용히 무시하는 것과 동일한 정책).
            return Map.of();
        }
        return values;
    }
}
