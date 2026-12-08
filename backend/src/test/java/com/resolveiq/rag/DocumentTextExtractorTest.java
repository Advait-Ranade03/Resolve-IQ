package com.resolveiq.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resolveiq.enums.FileType;
import com.resolveiq.exception.InvalidRequestException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class DocumentTextExtractorTest {

    private final DocumentTextExtractor extractor = new DocumentTextExtractor();

    static byte[] pdf(String text) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 700);
                content.showText(text);
                content.endText();
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void readsTextFromARealPdf() throws IOException {
        assertThat(extractor.extract(pdf("Restart the print spooler on PRN-01"), FileType.PDF))
                .isEqualTo("Restart the print spooler on PRN-01");
    }

    @Test
    void cleansExtractionNoise() {
        String raw = "﻿Title\r\n\r\n\r\n\r\ncon-\nnection  \u0000lost   \nend";
        assertThat(DocumentTextExtractor.clean(raw)).isEqualTo("Title\n\nconnection  lost\nend");
    }

    @Test
    void explainsWhyAFileIsRefused() throws IOException {
        assertThatThrownBy(() -> extractor.extract("not a pdf at all".getBytes(StandardCharsets.UTF_8), FileType.PDF))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("could not be read");
        assertThatThrownBy(() -> extractor.extract(new byte[] {(byte) 0xC3, (byte) 0x28, 65, 66}, FileType.TXT))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("UTF-8");
        assertThatThrownBy(() -> extractor.extract(pdf(""), FileType.PDF)).hasMessageContaining("OCR");
        assertThatThrownBy(() -> extractor.typeOf("exe")).isInstanceOf(InvalidRequestException.class);
    }
}
