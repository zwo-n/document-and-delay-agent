package com.customs.ai.tool;

import com.customs.ai.provider.OCRProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class OCRToolTest {

    private final OCRProvider ocrProvider = mock(OCRProvider.class);
    private final OCRTool tool = new OCRTool(ocrProvider);

    @Test
    void image파일은_OCRProvider를_호출한다() {
        byte[] image = "fake-image".getBytes();
        when(ocrProvider.extractText("invoice.png", "image/png")).thenReturn("ocr text");

        OCRTool.OcrResult result = tool.extractText("invoice.png", "image/png", image);

        assertThat(result.usedOcr()).isTrue();
        assertThat(result.kind()).isEqualTo(OCRTool.DocumentKind.IMAGE);
        assertThat(result.text()).isEqualTo("ocr text");
    }

    @Test
    void 알수없는_파일도_안전하게_OCRProvider를_호출한다() {
        when(ocrProvider.extractText("unknown.bin", "application/octet-stream")).thenReturn("fallback text");

        OCRTool.OcrResult result = tool.extractText("unknown.bin", "application/octet-stream", "bytes".getBytes());

        assertThat(result.usedOcr()).isTrue();
        assertThat(result.kind()).isEqualTo(OCRTool.DocumentKind.UNKNOWN);
        assertThat(result.text()).isEqualTo("fallback text");
    }
}
