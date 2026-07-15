package com.customs.ai.tool;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * LibreOffice(soffice) 헤드리스 모드로 .docx를 .pdf로 변환한다.
 *
 * <p>LibreOffice는 로컬 개발 환경에는 없을 수 있다 (실제로 이 워크스페이스에도 미설치 상태로
 * 확인됨). 배포는 ECS 컨테이너 이미지에 LibreOffice를 설치해 사용하는 것으로 결정되었으므로,
 * 로컬에서는 변환이 조용히 스킵되고(Optional.empty()) docx만 저장되도록 방어적으로 동작한다.
 */
@Component
public class DocxToPdfConverter {

    private static final Logger log = LoggerFactory.getLogger(DocxToPdfConverter.class);

    @Value("${libreoffice.executable:soffice}")
    private String sofficeExecutable;

    /**
     * @param docxFile 변환할 .docx 파일
     * @return 변환된 .pdf 파일 경로. LibreOffice가 없거나 변환에 실패하면 empty.
     */
    public Optional<Path> convertToPdf(Path docxFile) {
        if (!isAvailable()) {
            log.warn("[DocxToPdfConverter] LibreOffice(soffice)를 찾을 수 없어 PDF 변환을 건너뜁니다. "
                    + "배포 환경(ECS)에는 설치되어 있어야 합니다.");
            return Optional.empty();
        }

        try {
            Path outputDir = docxFile.getParent();
            ProcessBuilder pb = new ProcessBuilder(
                    sofficeExecutable, "--headless", "--convert-to", "pdf",
                    "--outdir", outputDir.toString(), docxFile.toString()
            );
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output = new String(process.getInputStream().readAllBytes());
            boolean finished = process.waitFor(30, TimeUnit.SECONDS);

            if (!finished) {
                process.destroyForcibly();
                log.warn("[DocxToPdfConverter] PDF 변환 시간 초과 (30초): {}", docxFile);
                return Optional.empty();
            }
            if (process.exitValue() != 0) {
                log.warn("[DocxToPdfConverter] PDF 변환 실패 (exit={}): {}", process.exitValue(), output);
                return Optional.empty();
            }

            String baseName = docxFile.getFileName().toString().replaceFirst("\\.docx$", "");
            Path pdfFile = outputDir.resolve(baseName + ".pdf");
            if (!Files.isRegularFile(pdfFile)) {
                log.warn("[DocxToPdfConverter] 변환된 PDF 파일을 찾을 수 없습니다: {}", pdfFile);
                return Optional.empty();
            }
            return Optional.of(pdfFile);
        } catch (IOException | InterruptedException e) {
            log.warn("[DocxToPdfConverter] PDF 변환 중 오류: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private boolean isAvailable() {
        try {
            Process process = new ProcessBuilder(sofficeExecutable, "--version").start();
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            return finished && process.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }
}
