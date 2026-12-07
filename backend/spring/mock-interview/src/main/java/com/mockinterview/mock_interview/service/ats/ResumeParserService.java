package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.ParsedResumeDto;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.xwpf.usermodel.*;
import org.apache.tika.Tika;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ResumeParserService {

    private static final int MAX_DOCUMENT_PAGES = 30;
    private static final int MAX_EXTRACTED_CHARACTERS = 150_000;

    private static ResumeValidationException documentLimit() {
        return new ResumeValidationException("The document exceeds the resume parsing limits.",
                HttpStatus.PAYLOAD_TOO_LARGE, "DOCUMENT_LIMIT_EXCEEDED");
    }

    private static final Pattern EMAIL_PATTERN = Pattern.compile("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(?\\d{2,4}\\)?[\\s.-]?)?\\d{3,5}[\\s.-]?\\d{4,5}");
    private static final Pattern LINKEDIN_PATTERN = Pattern.compile("(?:https?://)?(?:www\\.)?linkedin\\.com/in/[a-zA-Z0-9_-]+/?", Pattern.CASE_INSENSITIVE);
    private static final Pattern GITHUB_PATTERN = Pattern.compile("(?:https?://)?(?:www\\.)?github\\.com/[a-zA-Z0-9_-]+/?", Pattern.CASE_INSENSITIVE);
    private static final Pattern PORTFOLIO_PATTERN = Pattern.compile("https?://(?!(?:www\\.)?(?:linkedin|github)\\.com)[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(?:/[^\\s]*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern GOV_ID_PATTERN = Pattern.compile("\\b(?:\\d{4}\\s?\\d{4}\\s?\\d{4}|[A-Z]{5}\\d{4}[A-Z]|\\d{3}-\\d{2}-\\d{4})\\b");

    private final ResumeSectionDetector sectionDetector;
    private final Tika tika = new Tika();

    @Value("${resume.max.file-size-mb:5}")
    private int maxFileSizeMb;

    public ResumeParserService(ResumeSectionDetector sectionDetector) {
        this.sectionDetector = sectionDetector;
    }

    public ParsedResumeDto parseBytes(byte[] bytes, String fileName) {
        if (bytes == null || bytes.length == 0) {
            throw new ResumeValidationException("The resume file is empty.", HttpStatus.BAD_REQUEST, "EMPTY_FILE");
        }

        long maxBytes = (long) maxFileSizeMb * 1024L * 1024L;
        if (bytes.length > maxBytes) {
            throw new ResumeValidationException(
                    "File size exceeds the maximum limit of " + maxFileSizeMb + " MB.",
                    HttpStatus.BAD_REQUEST,
                    "FILE_TOO_LARGE"
            );
        }

        String safeName = (fileName == null || fileName.isBlank()) ? "resume" : fileName.trim();
        String detectedMime = detectMimeType(bytes, safeName);

        boolean isPdf = "application/pdf".equalsIgnoreCase(detectedMime) || safeName.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean isDocx = "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equalsIgnoreCase(detectedMime)
                || safeName.toLowerCase(Locale.ROOT).endsWith(".docx");

        if ("application/msword".equalsIgnoreCase(detectedMime) || safeName.toLowerCase(Locale.ROOT).endsWith(".doc")) {
            throw new ResumeValidationException(
                    "Legacy .doc binary format is not supported for deep ATS parsing. Please save and upload as PDF or DOCX.",
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_DOC_FORMAT"
            );
        }

        if (!isPdf && !isDocx) {
            throw new ResumeValidationException(
                    "Unsupported file format (" + detectedMime + "). Please upload a valid PDF or DOCX resume.",
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_FORMAT"
            );
        }

        if (isPdf && isPdfMagic(bytes)) {
            return parsePdf(bytes, safeName, detectedMime);
        } else if (isDocx && isZipMagic(bytes)) {
            return parseDocx(bytes, safeName, detectedMime);
        } else {
            throw new ResumeValidationException(
                    "File content does not match a valid PDF or DOCX structure.",
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_CONTENT"
            );
        }
    }

    public ParsedResumeDto parseRawText(String rawText, String resumeName) {
        if (rawText == null || rawText.trim().length() < 40) {
            throw new ResumeValidationException(
                    "Resume text is too short or empty. Please provide at least 40 characters of resume content.",
                    HttpStatus.BAD_REQUEST,
                    "INSUFFICIENT_TEXT"
            );
        }
        String normalized = normalizeLineBreaks(rawText);
        ParsedResumeDto.ParsedResumeDtoBuilder builder = ParsedResumeDto.builder()
                .fileName(resumeName != null && !resumeName.isBlank() ? resumeName : "Pasted Resume")
                .detectedMimeType("text/plain")
                .pageCount(Math.max(1, (int) Math.ceil(countWords(normalized) / 450.0)))
                .readingOrderScore(1.0);

        return finalizeParsedResume(builder, normalized, normalized, "");
    }

    private ParsedResumeDto parsePdf(byte[] bytes, String fileName, String mime) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            if (document.isEncrypted()) {
                throw new ResumeValidationException(
                        "This PDF is password-protected or encrypted. Please upload an unlocked, text-based PDF or DOCX.",
                        HttpStatus.BAD_REQUEST,
                        "PASSWORD_PROTECTED_PDF"
                );
            }

            int pageCount = document.getNumberOfPages();
            if (pageCount > MAX_DOCUMENT_PAGES) throw documentLimit();
            int imageCount = countPdfImages(document);

            LayoutAwarePdfStripper stripper = new LayoutAwarePdfStripper();
            stripper.setSortByPosition(true);
            String extracted = stripper.getText(document);
            String normalized = normalizeLineBreaks(extracted);

            int words = countWords(normalized);
            if (normalized.length() < 40 || words < 10) {
                throw new ResumeValidationException(
                        "This PDF appears to be scanned or image-based with insufficient extractable text. Please upload a text-based PDF or DOCX resume.",
                        HttpStatus.BAD_REQUEST,
                        "SCANNED_OR_IMAGE_PDF"
                );
            }

            ParsedResumeDto.ParsedResumeDtoBuilder builder = ParsedResumeDto.builder()
                    .fileName(fileName)
                    .detectedMimeType(mime)
                    .pageCount(Math.max(1, pageCount))
                    .multiColumnSuspected(stripper.isMultiColumnSuspected())
                    .hasImages(imageCount > 0)
                    .imageCount(imageCount)
                    .readingOrderScore(stripper.isMultiColumnSuspected() ? 0.78 : 0.98);

            return finalizeParsedResume(builder, normalized, normalized, "");
        } catch (InvalidPasswordException e) {
            throw new ResumeValidationException(
                    "This PDF is password-protected. Please remove the password and upload again.",
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_PROTECTED_PDF"
            );
        } catch (ResumeValidationException e) {
            throw e;
        } catch (IOException e) {
            throw new ResumeValidationException(
                    "Could not read the PDF file. The file may be corrupted.",
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PDF"
            );
        }
    }

    private ParsedResumeDto parseDocx(byte[] bytes, String fileName, String mime) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
             XWPFDocument doc = new XWPFDocument(bais)) {

            StringBuilder bodyText = new StringBuilder();
            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph p) {
                    String text = p.getText();
                    if (text != null && !text.isBlank()) {
                        bodyText.append(text.trim()).append('\n');
                    }
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        List<String> cells = new ArrayList<>();
                        for (XWPFTableCell cell : row.getTableCells()) {
                            String cText = cell.getText();
                            if (cText != null && !cText.isBlank()) {
                                cells.add(cText.trim());
                            }
                        }
                        if (!cells.isEmpty()) {
                            bodyText.append(String.join(" | ", cells)).append('\n');
                        }
                    }
                }
                if (bodyText.length() > MAX_EXTRACTED_CHARACTERS) throw documentLimit();
            }

            StringBuilder headerFooterText = new StringBuilder();
            for (XWPFHeader header : doc.getHeaderList()) {
                String t = header.getText();
                if (t != null && !t.isBlank()) headerFooterText.append(t.trim()).append('\n');
            }
            for (XWPFFooter footer : doc.getFooterList()) {
                String t = footer.getText();
                if (t != null && !t.isBlank()) headerFooterText.append(t.trim()).append('\n');
            }

            if (bodyText.length() + headerFooterText.length() > MAX_EXTRACTED_CHARACTERS) throw documentLimit();
            String normalizedBody = normalizeLineBreaks(bodyText.toString());
            String normalizedHf = normalizeLineBreaks(headerFooterText.toString());
            String combined = (normalizedHf.isBlank() ? normalizedBody : normalizedHf + "\n" + normalizedBody).trim();

            if (combined.length() < 40 || countWords(combined) < 10) {
                throw new ResumeValidationException(
                        "The DOCX file contains insufficient extractable text. Please upload a complete text-based resume.",
                        HttpStatus.BAD_REQUEST,
                        "INSUFFICIENT_TEXT"
                );
            }

            int tableCount = doc.getTables().size();
            int imageCount = doc.getAllPictures().size();

            ParsedResumeDto.ParsedResumeDtoBuilder builder = ParsedResumeDto.builder()
                    .fileName(fileName)
                    .detectedMimeType(mime)
                    .pageCount(Math.max(1, (int) Math.ceil(countWords(combined) / 450.0)))
                    .hasTables(tableCount > 0)
                    .tableCount(tableCount)
                    .hasImages(imageCount > 0)
                    .imageCount(imageCount)
                    .multiColumnSuspected(false)
                    .readingOrderScore(tableCount > 2 ? 0.84 : 0.98);

            return finalizeParsedResume(builder, combined, normalizedBody, normalizedHf);
        } catch (ResumeValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new ResumeValidationException(
                    "Could not read the DOCX file. The file may be corrupted or invalid.",
                    HttpStatus.BAD_REQUEST,
                    "INVALID_DOCX"
            );
        }
    }

    private ParsedResumeDto finalizeParsedResume(
            ParsedResumeDto.ParsedResumeDtoBuilder builder,
            String fullText,
            String bodyText,
            String headerFooterText) {

        String email = extractFirst(EMAIL_PATTERN, fullText);
        String phone = extractPhone(fullText);
        String linkedin = extractFirst(LINKEDIN_PATTERN, fullText);
        String github = extractFirst(GITHUB_PATTERN, fullText);
        String portfolio = extractFirst(PORTFOLIO_PATTERN, fullText);

        boolean bodyHasEmailOrPhone = extractFirst(EMAIL_PATTERN, bodyText) != null || extractPhone(bodyText) != null;
        boolean hfHasEmailOrPhone = !headerFooterText.isBlank()
                && (extractFirst(EMAIL_PATTERN, headerFooterText) != null || extractPhone(headerFooterText) != null);
        boolean headerFooterOnlyContact = !bodyHasEmailOrPhone && hfHasEmailOrPhone;

        Map<String, String> sections = sectionDetector.detectSections(fullText);
        List<String> sectionNames = sections.keySet().stream()
                .filter(k -> !"HEADER".equals(k))
                .toList();

        boolean brokenText = fullText.contains("\uFFFD") || hasAbnormalSymbolRatio(fullText);
        boolean unusualChars = containsUnusualSymbols(fullText);
        boolean excessiveWhitespace = Pattern.compile("(\\r?\\n\\s*){4,}").matcher(fullText).find();
        String candidateName = extractCandidateName(fullText, email);
        String sanitized = sanitizeForAi(fullText, email, phone);
        if (candidateName != null && !candidateName.isBlank()) {
            sanitized = sanitized.replace(candidateName, "[NAME_REDACTED]");
        }

        return builder
                .wordCount(countWords(fullText))
                .characterCount(fullText.length())
                .candidateName(candidateName)
                .email(email)
                .phone(phone)
                .linkedinUrl(linkedin)
                .githubUrl(github)
                .portfolioUrl(portfolio)
                .headerFooterOnlyContact(headerFooterOnlyContact)
                .brokenTextExtraction(brokenText)
                .unusualCharacters(unusualChars)
                .excessiveWhitespace(excessiveWhitespace)
                .sections(sections)
                .detectedSectionNames(sectionNames)
                .rawText(fullText)
                .sanitizedText(sanitized)
                .build();
    }

    public static String sanitizeForAi(String text, String email, String phone) {
        if (text == null) return "";
        String sanitized = text.replaceAll("(?im)^\\s*(?:home |residential |mailing )?address\\s*[:\\-].*$", "[ADDRESS_REDACTED]");
        sanitized = LINKEDIN_PATTERN.matcher(sanitized).replaceAll("[PROFILE_REDACTED]");
        sanitized = GITHUB_PATTERN.matcher(sanitized).replaceAll("[PROFILE_REDACTED]");
        sanitized = PORTFOLIO_PATTERN.matcher(sanitized).replaceAll("[URL_REDACTED]");
        if (email != null) {
            sanitized = sanitized.replace(email, "[EMAIL_REDACTED]");
        }
        sanitized = EMAIL_PATTERN.matcher(sanitized).replaceAll("[EMAIL_REDACTED]");
        if (phone != null) {
            sanitized = sanitized.replace(phone, "[PHONE_REDACTED]");
        }
        sanitized = PHONE_PATTERN.matcher(sanitized).replaceAll("[PHONE_REDACTED]");
        sanitized = GOV_ID_PATTERN.matcher(sanitized).replaceAll("[ID_REDACTED]");
        return sanitized;
    }

    public static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(Objects.hashCode(input));
        }
    }

    public static String sha256Bytes(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private String detectMimeType(byte[] bytes, String fileName) {
        try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes)) {
            return tika.detect(bais, fileName);
        } catch (Exception e) {
            return "application/octet-stream";
        }
    }

    private boolean isPdfMagic(byte[] bytes) {
        return bytes.length >= 4 && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
    }

    private boolean isZipMagic(byte[] bytes) {
        return bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K';
    }

    private int countPdfImages(PDDocument doc) {
        int count = 0;
        for (PDPage page : doc.getPages()) {
            PDResources resources = page.getResources();
            if (resources == null) continue;
            for (COSName name : resources.getXObjectNames()) {
                try {
                    if (resources.getXObject(name) instanceof PDImageXObject) {
                        count++;
                    }
                } catch (IOException ignored) {
                }
            }
        }
        return count;
    }

    private String normalizeLineBreaks(String text) {
        return text == null ? "" : text.replace("\r\n", "\n").replace("\r", "\n").trim();
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.trim().split("\\s+").length;
    }

    private String extractFirst(Pattern pattern, String text) {
        if (text == null) return null;
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group().trim() : null;
    }

    private String extractPhone(String text) {
        if (text == null) return null;
        Matcher m = PHONE_PATTERN.matcher(text);
        while (m.find()) {
            String candidate = m.group().trim();
            String digitsOnly = candidate.replaceAll("\\D", "");
            if (digitsOnly.length() >= 10 && digitsOnly.length() <= 15) {
                return candidate;
            }
        }
        return null;
    }

    private String extractCandidateName(String text, String email) {
        if (text == null || text.isBlank()) return null;
        String[] lines = text.split("\\n");
        for (int i = 0; i < Math.min(5, lines.length); i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) continue;
            if (email != null && line.contains(email)) continue;
            if (line.length() >= 3 && line.length() <= 50 && line.matches("^[A-Za-z][A-Za-z .'-]+$")) {
                return line;
            }
        }
        return null;
    }

    private boolean hasAbnormalSymbolRatio(String text) {
        if (text == null || text.isEmpty()) return false;
        int nonPrintable = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 32 && c != '\n' && c != '\t' && c != '\r') {
                nonPrintable++;
            }
        }
        return ((double) nonPrintable / text.length()) > 0.02;
    }

    private boolean containsUnusualSymbols(String text) {
        if (text == null) return false;
        // Private-use area unicode glyphs (icon fonts like FontAwesome)
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\uE000' && c <= '\uF8FF') {
                return true;
            }
        }
        return false;
    }

    private static class LayoutAwarePdfStripper extends PDFTextStripper {
        private int multiGapLines = 0;
        private int totalLines = 0;
        private int extractedCharacters;

        LayoutAwarePdfStripper() {
        }

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
            extractedCharacters += text.length();
            if (extractedCharacters > MAX_EXTRACTED_CHARACTERS) throw documentLimit();
            totalLines++;
            if (textPositions != null && textPositions.size() > 4) {
                float maxGap = 0f;
                for (int i = 1; i < textPositions.size(); i++) {
                    TextPosition prev = textPositions.get(i - 1);
                    TextPosition curr = textPositions.get(i);
                    float gap = curr.getXDirAdj() - (prev.getXDirAdj() + prev.getWidthDirAdj());
                    if (gap > maxGap) {
                        maxGap = gap;
                    }
                }
                if (maxGap > 55f) {
                    multiGapLines++;
                }
            }
            super.writeString(text, textPositions);
        }

        boolean isMultiColumnSuspected() {
            return totalLines > 10 && ((double) multiGapLines / totalLines) > 0.22;
        }
    }
}
