package com.mockinterview.mock_interview.service.ats;

import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ResumeSectionDetector {

    private static final Map<String, List<String>> SECTION_HEADINGS = new LinkedHashMap<>();

    static {
        SECTION_HEADINGS.put("SUMMARY", List.of(
                "summary", "professional summary", "career summary", "executive summary",
                "profile", "professional profile", "objective", "career objective", "about me"
        ));
        SECTION_HEADINGS.put("SKILLS", List.of(
                "skills", "technical skills", "core competencies", "competencies",
                "technologies", "tech stack", "tools and technologies", "soft skills", "programming languages"
        ));
        SECTION_HEADINGS.put("EDUCATION", List.of(
                "education", "academic background", "academic qualifications", "qualifications",
                "educational qualifications", "academics"
        ));
        SECTION_HEADINGS.put("EXPERIENCE", List.of(
                "experience", "work experience", "professional experience", "employment history",
                "career history", "work history"
        ));
        SECTION_HEADINGS.put("INTERNSHIPS", List.of(
                "internships", "internship", "internship experience", "industrial training"
        ));
        SECTION_HEADINGS.put("PROJECTS", List.of(
                "projects", "academic projects", "personal projects", "key projects",
                "major projects", "software projects", "technical projects"
        ));
        SECTION_HEADINGS.put("CERTIFICATIONS", List.of(
                "certifications", "certificates", "courses", "training",
                "licenses & certifications", "licenses and certifications", "online courses"
        ));
        SECTION_HEADINGS.put("ACHIEVEMENTS", List.of(
                "achievements", "accomplishments", "honors & awards", "honors and awards",
                "awards", "extracurricular activities", "activities"
        ));
        SECTION_HEADINGS.put("PUBLICATIONS", List.of(
                "publications", "research", "research papers", "papers"
        ));
        SECTION_HEADINGS.put("COURSEWORK", List.of(
                "relevant coursework", "coursework", "key courses", "core subjects"
        ));
        SECTION_HEADINGS.put("LANGUAGES", List.of(
                "languages", "spoken languages"
        ));
    }

    private static final Pattern CLEAN_HEADING_PATTERN = Pattern.compile("^[^a-zA-Z0-9]+|[:|\\-–—\\s]+$");

    public Map<String, String> detectSections(String rawText) {
        Map<String, String> sections = new LinkedHashMap<>();
        if (rawText == null || rawText.isBlank()) {
            return sections;
        }

        String[] lines = rawText.split("\\r?\\n");
        String currentSection = "HEADER";
        StringBuilder buffer = new StringBuilder();

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                if (buffer.length() > 0) {
                    buffer.append('\n');
                }
                continue;
            }

            String matchedSection = matchHeading(trimmed);
            if (matchedSection != null) {
                flushSection(sections, currentSection, buffer);
                currentSection = matchedSection;
                buffer.setLength(0);
            } else {
                if (buffer.length() > 0) {
                    buffer.append('\n');
                }
                buffer.append(trimmed);
            }
        }
        flushSection(sections, currentSection, buffer);
        return sections;
    }

    private void flushSection(Map<String, String> sections, String sectionName, StringBuilder content) {
        String text = content.toString().trim();
        if (!text.isEmpty()) {
            sections.merge(sectionName, text, (existing, addition) -> existing + "\n" + addition);
        }
    }

    public String matchHeading(String line) {
        if (line == null) return null;
        String candidate = line.trim();
        // Headings are typically short (<= 55 chars, <= 6 words)
        if (candidate.length() > 55 || candidate.split("\\s+").length > 6) {
            return null;
        }
        String normalized = CLEAN_HEADING_PATTERN.matcher(candidate).replaceAll("")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();

        for (Map.Entry<String, List<String>> entry : SECTION_HEADINGS.entrySet()) {
            for (String alias : entry.getValue()) {
                if (normalized.equals(alias)) {
                    return entry.getKey();
                }
            }
        }

        // Check prefix like "SKILLS: Java, Python"
        int colonIdx = candidate.indexOf(':');
        if (colonIdx > 2 && colonIdx < 35) {
            String beforeColon = candidate.substring(0, colonIdx).toLowerCase(Locale.ROOT).trim();
            for (Map.Entry<String, List<String>> entry : SECTION_HEADINGS.entrySet()) {
                if (entry.getValue().contains(beforeColon)) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }
}
