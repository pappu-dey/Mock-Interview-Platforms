package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.CandidateLevel;
import com.mockinterview.mock_interview.dto.ats.FormattingIssueDto;
import com.mockinterview.mock_interview.dto.ats.IssueSeverity;
import com.mockinterview.mock_interview.dto.ats.ParsedResumeDto;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ResumeFormattingService {

    private static final Pattern DATE_MONTH_YEAR = Pattern.compile("\\b(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\\s+\\d{4}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_SLASH = Pattern.compile("\\b\\d{1,2}/\\d{4}\\b");
    private static final Pattern DATE_ISO = Pattern.compile("\\b\\d{4}-\\d{2}\\b");

    public List<FormattingIssueDto> analyzeFormatting(ParsedResumeDto parsed, CandidateLevel level) {
        List<FormattingIssueDto> issues = new ArrayList<>();
        if (parsed == null) {
            return issues;
        }

        if (parsed.isBrokenTextExtraction()) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("BROKEN_TEXT_EXTRACTION")
                    .title("Broken or corrupted text encoding detected")
                    .description("Some characters in the document did not extract cleanly (replacement or garbled glyphs).")
                    .severity(IssueSeverity.CRITICAL)
                    .evidence("Detected Unicode replacement characters or abnormal symbol density.")
                    .recommendation("Re-export your resume using standard fonts (Calibri, Arial, Inter, Times New Roman) from Word or Google Docs.")
                    .compatibilityRisk(false)
                    .build());
        }

        if (parsed.isUnusualCharacters()) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("UNUSUAL_CHARACTERS")
                    .title("Unusual decorative symbols or non-standard bullets")
                    .description("Special icon glyphs or non-standard symbols may be skipped or misread by older ATS parsers.")
                    .severity(IssueSeverity.WARNING)
                    .evidence("Non-standard symbols or icon-font characters found in text.")
                    .recommendation("Use standard bullet characters (• or -) and plain text labels instead of icon fonts.")
                    .compatibilityRisk(true)
                    .build());
        }

        if (parsed.isHeaderFooterOnlyContact()) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("HEADER_FOOTER_CONTACT")
                    .title("Contact information appears only in document header/footer")
                    .description("Some ATS parsers ignore content placed inside Word headers or footers.")
                    .severity(IssueSeverity.WARNING)
                    .evidence("Email or phone was found in DOCX header/footer but not in the main document body.")
                    .recommendation("Move your name, email, and phone number into the main body at the top of page 1.")
                    .compatibilityRisk(true)
                    .build());
        }

        if (parsed.getEmail() == null && parsed.getPhone() == null) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("MISSING_CONTACT_INFO")
                    .title("Missing extractable contact information")
                    .description("Neither an email address nor a phone number was detected in the extracted text.")
                    .severity(IssueSeverity.CRITICAL)
                    .evidence("Email: missing, Phone: missing.")
                    .recommendation("Add a plain-text email address and phone number at the top of your resume.")
                    .compatibilityRisk(false)
                    .build());
        } else if (parsed.getEmail() == null) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("MISSING_EMAIL")
                    .title("Email address not detected")
                    .severity(IssueSeverity.WARNING)
                    .description("No standard email address was found in the resume text.")
                    .evidence("Phone detected, email not found.")
                    .recommendation("Include a professional email address in plain text.")
                    .compatibilityRisk(false)
                    .build());
        }

        if (parsed.isMultiColumnSuspected()) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("MULTI_COLUMN_LAYOUT")
                    .title("Potential multi-column layout detected")
                    .description("Multi-column layouts can sometimes cause older ATS parsers to merge unrelated lines out of reading order.")
                    .severity(IssueSeverity.WARNING)
                    .evidence("Multiple horizontal text clusters detected on the same vertical lines.")
                    .recommendation("Verify the extracted text order looks correct; consider a clean single-column layout for maximum ATS compatibility.")
                    .compatibilityRisk(true)
                    .build());
        }

        if (parsed.isHasTables() && parsed.getTableCount() > 1) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("EXCESSIVE_TABLES")
                    .title("Multiple tables detected in resume")
                    .description("Heavy use of tables for layout can disrupt linear text extraction in some ATS systems.")
                    .severity(parsed.getTableCount() >= 4 ? IssueSeverity.WARNING : IssueSeverity.INFORMATIONAL)
                    .evidence("Detected " + parsed.getTableCount() + " table(s) in the document.")
                    .recommendation("Use standard headings and lists rather than layout tables where possible.")
                    .compatibilityRisk(true)
                    .build());
        }

        if (parsed.isHasImages() && parsed.getImageCount() > 0) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("EMBEDDED_IMAGES")
                    .title("Images or graphics detected in document")
                    .description("ATS parsers cannot read text embedded inside images, charts, or skill-rating bars.")
                    .severity(parsed.getImageCount() > 3 ? IssueSeverity.WARNING : IssueSeverity.INFORMATIONAL)
                    .evidence("Detected " + parsed.getImageCount() + " embedded image(s)/graphic(s).")
                    .recommendation("Ensure all critical skills, headings, and metrics are written as selectable text rather than graphics.")
                    .compatibilityRisk(true)
                    .build());
        }

        if (parsed.isExcessiveWhitespace()) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("EXCESSIVE_WHITESPACE")
                    .title("Excessive blank lines or spacing")
                    .description("Large gaps or repeated blank lines can inflate page count and fragment sections.")
                    .severity(IssueSeverity.INFORMATIONAL)
                    .evidence("Frequent consecutive blank lines detected.")
                    .recommendation("Keep spacing consistent and compact between sections.")
                    .compatibilityRisk(false)
                    .build());
        }

        if (detectInconsistentDates(parsed.getRawText())) {
            parsed.setInconsistentDates(true);
            issues.add(FormattingIssueDto.builder()
                    .issueId("INCONSISTENT_DATE_FORMATS")
                    .title("Inconsistent date formats")
                    .description("Mixing different date formats (e.g., MM/YYYY and Month YYYY) reduces visual consistency and timeline clarity.")
                    .severity(IssueSeverity.INFORMATIONAL)
                    .evidence("Multiple distinct date styles found across the resume.")
                    .recommendation("Standardize on a single date format throughout, such as 'Jan 2024 – May 2025'.")
                    .compatibilityRisk(false)
                    .build());
        }

        if (parsed.getDetectedSectionNames() == null || parsed.getDetectedSectionNames().size() < 2) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("NON_STANDARD_HEADINGS")
                    .title("Few standard ATS section headings recognized")
                    .description("Standard headings like Education, Skills, Experience, and Projects help ATS categorize your background accurately.")
                    .severity(IssueSeverity.WARNING)
                    .evidence("Recognized sections: " + (parsed.getDetectedSectionNames() == null ? "none" : String.join(", ", parsed.getDetectedSectionNames())))
                    .recommendation("Use clear, standard section titles such as 'Technical Skills', 'Education', 'Projects', and 'Work Experience'.")
                    .compatibilityRisk(false)
                    .build());
        }

        checkLengthForLevel(parsed, level, issues);
        checkRepetition(parsed.getRawText(), issues);

        return issues;
    }

    private boolean detectInconsistentDates(String text) {
        if (text == null || text.isBlank()) return false;
        int styles = 0;
        if (DATE_MONTH_YEAR.matcher(text).find()) styles++;
        if (DATE_SLASH.matcher(text).find()) styles++;
        if (DATE_ISO.matcher(text).find()) styles++;
        return styles >= 2;
    }

    private void checkLengthForLevel(ParsedResumeDto parsed, CandidateLevel level, List<FormattingIssueDto> issues) {
        int pages = parsed.getPageCount();
        int words = parsed.getWordCount();
        if ((level == CandidateLevel.STUDENT || level == CandidateLevel.FRESHER) && pages > 2) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("RESUME_TOO_LONG_FRESHER")
                    .title("Resume length exceeds typical fresher recommendation")
                    .description("For students and freshers, a concise 1–2 page resume is generally preferred.")
                    .severity(IssueSeverity.WARNING)
                    .evidence("Detected " + pages + " pages (" + words + " words).")
                    .recommendation("Trim redundant details and focus on your strongest projects, skills, and education within 1–2 pages.")
                    .compatibilityRisk(false)
                    .build());
        } else if (words < 120) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("RESUME_TOO_SHORT")
                    .title("Resume content appears very brief")
                    .description("Very short resumes often lack enough detail about projects, skills, and responsibilities.")
                    .severity(IssueSeverity.WARNING)
                    .evidence("Extracted only " + words + " words.")
                    .recommendation("Expand project descriptions, technical skills, and coursework or experience details.")
                    .compatibilityRisk(false)
                    .build());
        }
    }

    private void checkRepetition(String text, List<FormattingIssueDto> issues) {
        if (text == null || text.isBlank()) return;
        String[] words = text.toLowerCase(Locale.ROOT).split("[^a-z0-9+#.]+");
        Map<String, Integer> freq = new HashMap<>();
        for (String w : words) {
            if (w.length() >= 4) {
                freq.merge(w, 1, Integer::sum);
            }
        }
        List<String> repeated = freq.entrySet().stream()
                .filter(e -> e.getValue() >= 12)
                .map(e -> e.getKey() + " (" + e.getValue() + "x)")
                .limit(5)
                .toList();

        if (!repeated.isEmpty()) {
            issues.add(FormattingIssueDto.builder()
                    .issueId("EXCESSIVE_REPETITION")
                    .title("High keyword repetition detected")
                    .description("Repeating the same terms excessively can look like keyword stuffing to reviewers and modern ATS.")
                    .severity(IssueSeverity.INFORMATIONAL)
                    .evidence("Frequently repeated terms: " + String.join(", ", repeated))
                    .recommendation("Use natural phrasing and demonstrate skills in context rather than repeating terms.")
                    .compatibilityRisk(false)
                    .build());
        }
    }
}
