package com.mockinterview.mock_interview.dto.ats;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParsedResumeDto {
    private String fileName;
    private String detectedMimeType;
    private int pageCount;
    private int wordCount;
    private int characterCount;

    // Contact & links
    private String candidateName;
    private String email;
    private String phone;
    private String location;
    private String linkedinUrl;
    private String githubUrl;
    private String portfolioUrl;

    // Layout & parseability signals
    private boolean multiColumnSuspected;
    private boolean hasTables;
    private int tableCount;
    private boolean hasImages;
    private int imageCount;
    private boolean headerFooterOnlyContact;
    private boolean inconsistentDates;
    private boolean excessiveWhitespace;
    private boolean unusualCharacters;
    private boolean brokenTextExtraction;
    private double readingOrderScore;

    @Builder.Default
    private Map<String, String> sections = new LinkedHashMap<>();

    @Builder.Default
    private List<String> detectedSectionNames = new ArrayList<>();

    private String rawText;
    private String sanitizedText;
}
