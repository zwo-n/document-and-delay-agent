package com.customs.ai.tool;

import com.customs.ai.provider.OCRProvider;
import com.customs.ai.provider.impl.BedrockConverseOCRProvider;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

/**
 * Document Agent Tool: OCR.
 *
 * <p>업로드된 파일의 타입을 자동 판단하여 OCR 사용 여부를 결정한다.
 * <ul>
 *   <li>텍스트 기반 PDF(이미 텍스트가 추출 가능) -&gt; OCR을 사용하지 않고 PDF에서 직접 텍스트 추출</li>
 *   <li>이미지로만 구성된 PDF(스캔본 등, 추출 가능한 텍스트가 없음) -&gt; OCR 사용</li>
 *   <li>jpg/png/jpeg -&gt; OCR 사용</li>
 * </ul>
 *
 * <p>실제 OCR 수행은 {@link OCRProvider}(Mock 또는 팀원이 만든 Bedrock Converse
 * 구현체 {@link BedrockConverseOCRProvider})에 위임한다. 이 Tool의 책임은
 * "OCR이 필요한지 판단"과 "필요 없을 때 PDF에서 직접 텍스트를 뽑는 것"이다.
 *
 * <p><b>BedrockConverseOCRProvider 연동 프로토콜(중요)</b>: 이 구현체는 파일 바이트를
 * 파라미터로 안 받고, 호출 전에 정적 메서드 {@code setFileBytes(byte[])}로 스레드로컬에
 * 미리 등록해둔 값을 읽는 2단계 프로토콜을 쓴다. 이 등록을 빠뜨리면 바이트가 없어
 * {@code "[No file content available]"}를 반환한다 (실제로 이 워크플로우에서 발생했던 버그).
 * 웹 서버 스레드는 재사용되므로, 호출 후 반드시 {@code clearFileBytes()}로 정리해야
 * 다음 요청이 이전 요청의 파일을 잘못 읽는 사고를 막을 수 있다.
 */
@Component
public class OCRTool {

    private static final Logger log = LoggerFactory.getLogger(OCRTool.class);

    /** OCR을 사용해야 하는 이미지 확장자 목록 */
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png");

    /** 텍스트 기반 PDF로 판정하기 위한 최소 글자 수 (이보다 적으면 이미지 PDF로 간주) */
    private static final int MIN_TEXT_LENGTH_FOR_TEXT_PDF = 20;

    private final OCRProvider ocrProvider;

    public OCRTool(OCRProvider ocrProvider) {
        this.ocrProvider = ocrProvider;
    }

    /** OCR Tool 실행 결과. usedOcr로 실제 OCR이 수행됐는지 판단 근거를 함께 제공한다. */
    public record OcrResult(String text, boolean usedOcr, DocumentKind kind) {}

    public enum DocumentKind { TEXT_PDF, IMAGE_PDF, IMAGE, UNKNOWN }

    /**
     * 파일 내용을 보고 타입을 자동 판단한 뒤, 필요한 경우에만 OCR을 수행해 텍스트를 추출한다.
     *
     * @param fileName    원본 파일명 (확장자 판별용)
     * @param contentType MIME 타입 (예: "application/pdf", "image/png")
     * @param content     파일 바이트
     */
    public OcrResult extractText(String fileName, String contentType, byte[] content) {
        DocumentKind kind = detectKind(fileName, contentType, content);
        log.info("[OCRTool] 파일 타입 판단: fileName={}, contentType={}, kind={}", fileName, contentType, kind);

        switch (kind) {
            case TEXT_PDF -> {
                String text = extractPdfText(content);
                return new OcrResult(text, false, kind);
            }
            case IMAGE_PDF, IMAGE -> {
                String text = callOcrProvider(fileName, contentType, content);
                return new OcrResult(text, true, kind);
            }
            default -> {
                // 알 수 없는 타입은 안전하게 OCR을 시도한다.
                String text = callOcrProvider(fileName, contentType, content);
                return new OcrResult(text, true, DocumentKind.UNKNOWN);
            }
        }
    }

    /**
     * OCRProvider를 호출한다. 구현체가 {@link BedrockConverseOCRProvider}이면 호출 전에
     * 파일 바이트를 등록하고, 호출 후(성공/실패 무관) 반드시 정리한다.
     */
    private String callOcrProvider(String fileName, String contentType, byte[] content) {
        boolean needsFileBytes = ocrProvider instanceof BedrockConverseOCRProvider;
        if (needsFileBytes) {
            BedrockConverseOCRProvider.setFileBytes(content);
        }
        try {
            return ocrProvider.extractText(fileName, contentType != null ? contentType : "");
        } finally {
            if (needsFileBytes) {
                BedrockConverseOCRProvider.clearFileBytes();
            }
        }
    }

    /** 파일 확장자/MIME 타입/PDF 내부 텍스트 존재 여부를 종합해 문서 종류를 판단한다. */
    private DocumentKind detectKind(String fileName, String contentType, byte[] content) {
        String extension = extractExtension(fileName);

        boolean looksLikeImage = IMAGE_EXTENSIONS.contains(extension)
                || (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("image/"));
        if (looksLikeImage) {
            return DocumentKind.IMAGE;
        }

        boolean looksLikePdf = "pdf".equals(extension)
                || (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("pdf"));
        if (looksLikePdf) {
            return hasExtractableText(content) ? DocumentKind.TEXT_PDF : DocumentKind.IMAGE_PDF;
        }

        return DocumentKind.UNKNOWN;
    }

    /** PDFBox로 텍스트 레이어가 있는지 확인한다. 텍스트가 거의 없으면 스캔 이미지 PDF로 간주한다. */
    private boolean hasExtractableText(byte[] content) {
        try (PDDocument document = PDDocument.load(content)) {
            String text = new PDFTextStripper().getText(document);
            return text != null && text.trim().length() >= MIN_TEXT_LENGTH_FOR_TEXT_PDF;
        } catch (IOException e) {
            log.warn("[OCRTool] PDF 텍스트 추출 판별 실패, 이미지 PDF로 간주합니다: {}", e.getMessage());
            return false;
        }
    }

    private String extractPdfText(byte[] content) {
        try (PDDocument document = PDDocument.load(content)) {
            return new PDFTextStripper().getText(document);
        } catch (IOException e) {
            log.error("[OCRTool] PDF 텍스트 추출 실패", e);
            return "";
        }
    }

    private String extractExtension(String fileName) {
        if (fileName == null || !fileName.contains(".")) return "";
        return fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
