package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.ParsedResumeDto;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ResumeParserServiceTest {

    private ResumeParserService parserService;

    @BeforeEach
    void setUp() {
        parserService = new ResumeParserService(new ResumeSectionDetector());
        ReflectionTestUtils.setField(parserService, "maxFileSizeMb", 5);
    }

    @Test
    void parsesValidPdfAndRedactsPii() throws Exception {
        byte[] pdfBytes = createPdf(
                "Arjun Sharma\n" +
                "arjun.sharma@example.com | +91 9876543210\n" +
                "EDUCATION\n" +
                "B.Tech Computer Science, 2024\n" +
                "SKILLS\n" +
                "Java, Spring Boot, MySQL, React.js\n" +
                "PROJECTS\n" +
                "Built an ATS Resume Analyzer using Java and React.",
                false
        );

        ParsedResumeDto parsed = parserService.parseBytes(pdfBytes, "arjun_resume.pdf");
        assertEquals("arjun.sharma@example.com", parsed.getEmail());
        assertNotNull(parsed.getPhone());
        assertTrue(parsed.getDetectedSectionNames().contains("EDUCATION"));
        assertTrue(parsed.getDetectedSectionNames().contains("SKILLS"));
        assertTrue(parsed.getDetectedSectionNames().contains("PROJECTS"));
        assertFalse(parsed.getSanitizedText().contains("arjun.sharma@example.com"));
        assertTrue(parsed.getSanitizedText().contains("[EMAIL_REDACTED]"));
    }

    @Test
    void rejectsScannedPdfWithInsufficientText() throws Exception {
        byte[] emptyPagePdf = createPdf("", false);
        ResumeValidationException ex = assertThrows(ResumeValidationException.class,
                () -> parserService.parseBytes(emptyPagePdf, "scanned.pdf"));
        assertEquals("SCANNED_OR_IMAGE_PDF", ex.getErrorCode());
    }

    @Test
    void rejectsPasswordProtectedPdf() throws Exception {
        byte[] encryptedPdf = createPdf("Protected resume text with enough words to pass length check.", true);
        ResumeValidationException ex = assertThrows(ResumeValidationException.class,
                () -> parserService.parseBytes(encryptedPdf, "locked.pdf"));
        assertEquals("PASSWORD_PROTECTED_PDF", ex.getErrorCode());
    }

    @Test
    void parsesValidDocxWithTables() throws Exception {
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            XWPFParagraph p1 = doc.createParagraph();
            p1.createRun().setText("Priya Patel | priya@example.com | 9876543210");
            XWPFParagraph p2 = doc.createParagraph();
            p2.createRun().setText("SKILLS");
            XWPFParagraph p3 = doc.createParagraph();
            p3.createRun().setText("Java, SQL, Spring Boot, Docker");
            XWPFTable table = doc.createTable(1, 2);
            table.getRow(0).getCell(0).setText("EDUCATION");
            table.getRow(0).getCell(1).setText("B.Tech IT 2025");
            doc.write(baos);
            docxBytes = baos.toByteArray();
        }

        ParsedResumeDto parsed = parserService.parseBytes(docxBytes, "priya.docx");
        assertTrue(parsed.isHasTables());
        assertEquals(1, parsed.getTableCount());
        assertEquals("priya@example.com", parsed.getEmail());
    }

    @Test
    void rejectsEmptyInvalidAndOversizedFiles() {
        assertThrows(ResumeValidationException.class, () -> parserService.parseBytes(new byte[0], "empty.pdf"));
        assertThrows(ResumeValidationException.class,
                () -> parserService.parseBytes("not a pdf".getBytes(StandardCharsets.UTF_8), "fake.pdf"));
        assertThrows(ResumeValidationException.class,
                () -> parserService.parseBytes(new byte[6 * 1024 * 1024], "big.pdf"));
    }

    private byte[] createPdf(String text, boolean encrypt) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            if (!text.isBlank()) {
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                    cs.newLineAtOffset(50, 720);
                    for (String line : text.split("\n")) {
                        cs.showText(line);
                        cs.newLineAtOffset(0, -16);
                    }
                    cs.endText();
                }
            }
            if (encrypt) {
                StandardProtectionPolicy spp = new StandardProtectionPolicy("owner123", "user123", new AccessPermission());
                doc.protect(spp);
            }
            doc.save(baos);
            return baos.toByteArray();
        }
    }
}
