package com.resolveiq.rag;

import com.resolveiq.enums.FileType;
import com.resolveiq.exception.InvalidRequestException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/** Extracts and cleans text. The way to read each file type is looked up as a function. */
@Component
public class DocumentTextExtractor {

    @FunctionalInterface
    private interface Extractor {
        String extract(byte[] file) throws IOException;
    }

    private static final Map<String, FileType> TYPES = Map.of(
            "pdf", FileType.PDF, "txt", FileType.TXT, "md", FileType.MARKDOWN, "markdown", FileType.MARKDOWN);

    private final Map<FileType, Extractor> extractors = Map.of(
            FileType.PDF, DocumentTextExtractor::readPdf,
            FileType.TXT, DocumentTextExtractor::readUtf8,
            FileType.MARKDOWN, DocumentTextExtractor::readUtf8);

    public FileType typeOf(String extension) {
        FileType type = TYPES.get(extension);
        if (type == null) {
            throw new InvalidRequestException("Only PDF, TXT and Markdown files are supported");
        }
        return type;
    }

    public String extract(byte[] file, FileType type) {
        String text;
        try {
            text = clean(extractors.get(type).extract(file));
        } catch (CharacterCodingException e) {
            throw new InvalidRequestException("The file is not valid UTF-8 text");
        } catch (IOException e) {
            throw new InvalidRequestException("The file could not be read. It may be damaged or password-protected.");
        }
        if (text.length() < 20) {
            throw new InvalidRequestException("No readable text was found. Scanned PDFs need OCR before uploading.");
        }
        return text;
    }

    private static String readPdf(byte[] file) throws IOException {
        try (PDDocument document = Loader.loadPDF(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    private static String readUtf8(byte[] file) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
    }

    static String clean(String text) {
        return text.replace("\uFEFF", "")
                .replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ')
                // PostgreSQL text cannot hold NUL; other control characters are extraction noise.
                .replaceAll("[\\p{Cntrl}&&[^\n\t]]", "")
                .replaceAll("(?<=\\p{L})-\n(?=\\p{Ll})", "") // words hyphenated across PDF lines
                .replaceAll("[ \t]+\n", "\n")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }
}
