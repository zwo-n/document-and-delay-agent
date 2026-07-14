package com.customs.ai.extract.cli;

import java.nio.file.Path;

/**
 * 프로젝트 루트(customs-ai-agent/) 기준 공용 디렉터리 경로를 계산하는 유틸.
 *
 * <p>Python 스크립트들은 {@code bedrock/} 디렉터리가 프로젝트 루트 바로 아래에 있다는
 * 전제로 {@code PROJECT_ROOT = dirname(dirname(abspath(__file__)))} 를 계산했다.
 * 이 Java 프로젝트({@code bedrock-java/})도 동일하게 프로젝트 루트(customs-ai-agent/)
 * 바로 아래에 위치하므로, 실행 시 현재 작업 디렉터리(user.dir, 보통 {@code ./gradlew run}을
 * 실행하는 {@code bedrock-java/})의 부모 디렉터리를 프로젝트 루트로 사용한다.
 *
 * <p>시스템 프로퍼티 {@code -Dproject.root=...} 로 명시적으로 override할 수 있다
 * (테스트나 다른 위치에서 실행할 때 사용).
 */
final class ProjectPaths {

    private static final String TEST_DOCS_DIR_NAME = "테스트_검증용 문서";

    private ProjectPaths() {
    }

    static Path projectRoot() {
        String override = System.getProperty("project.root");
        if (override != null && !override.isBlank()) {
            return Path.of(override).toAbsolutePath().normalize();
        }

        Path cwd = Path.of("").toAbsolutePath();
        if ("bedrock-java".equals(cwd.getFileName().toString()) && cwd.getParent() != null) {
            return cwd.getParent();
        }
        return cwd;
    }

    static Path testDocsDir() {
        return projectRoot().resolve(TEST_DOCS_DIR_NAME);
    }

    static Path templatesDir() {
        return projectRoot().resolve("templates");
    }

    static Path outputDir() {
        return projectRoot().resolve("output");
    }

    static Path extractedDir() {
        return projectRoot().resolve("extracted");
    }
}
