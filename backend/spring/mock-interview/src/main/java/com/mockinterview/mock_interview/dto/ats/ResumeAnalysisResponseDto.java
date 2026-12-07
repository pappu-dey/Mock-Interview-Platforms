package com.mockinterview.mock_interview.dto.ats;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ResumeAnalysisResponseDto {
    private Long id;
    private Integer resumeId;
    private String resumeName;
    private AnalysisMode analysisMode;
    private CandidateLevel candidateLevel;
    private String targetRole;
    private String companyName;
    private AnalysisStatus status;
    private boolean aiUsed;
    private boolean cached;

    private Double atsScore;
    private String scoreClassification;
    private String scoringVersion;
    private String promptVersion;
    private String modelVersion;
    private String summary;
    private String disclaimer;

    @Builder.Default
    private List<ScoreCategoryDto> scoreBreakdown = new ArrayList<>();

    private ParsedResumeSummary parsedResume;

    @Builder.Default
    private List<FormattingIssueDto> formattingIssues = new ArrayList<>();

    private SkillAnalysisDto skillAnalysis;

    @Builder.Default
    private List<EligibilityCheckItem> eligibilityChecks = new ArrayList<>();

    @Builder.Default
    private List<String> eligibilityConcerns = new ArrayList<>();

    private GeminiAnalysisDto.ContentEvaluation contentEvaluation;

    @Builder.Default
    private List<GeminiAnalysisDto.GrammarIssue> grammarIssues = new ArrayList<>();

    @Builder.Default
    private List<GeminiAnalysisDto.ProjectAnalysis> projectAnalysis = new ArrayList<>();

    private GeminiAnalysisDto.ExperienceAnalysis experienceAnalysis;
    private GeminiAnalysisDto.EducationAnalysis educationAnalysis;

    @Builder.Default
    private List<String> strengths = new ArrayList<>();

    @Builder.Default
    private List<String> weaknesses = new ArrayList<>();

    @Builder.Default
    private List<RecommendationItem> recommendations = new ArrayList<>();

    @Builder.Default
    private List<GeminiAnalysisDto.RewrittenBullet> rewrittenBullets = new ArrayList<>();

    @Builder.Default
    private List<String> recommendedLearningTopics = new ArrayList<>();

    @Builder.Default
    private List<PlacementIntegrationAction> integrationActions = new ArrayList<>();

    @Builder.Default
    private List<String> uncertainties = new ArrayList<>();

    @Builder.Default
    private List<String> processingStages = new ArrayList<>();

    private LocalDateTime createdAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParsedResumeSummary {
        private int pageCount;
        private int wordCount;
        private String detectedMimeType;
        private boolean hasEmail;
        private boolean hasPhone;
        private boolean hasLinkedin;
        private boolean hasGithub;
        private boolean hasPortfolio;
        private String location;
        private List<String> detectedSections;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EligibilityCheckItem {
        private String requirement;
        private String category; // EDUCATION | EXPERIENCE | QUALIFICATION | MANDATORY_SKILL
        private RequirementStatus status;
        private String label; // Meets requirement | Does not meet stated requirement | Insufficient information | Not applicable
        private String details;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecommendationItem {
        private RecommendationPriority priority;
        private String category;
        private String title;
        private String issue;
        private String whyItMatters;
        private String evidence;
        private String howToFix;
        private String affectedScoreCategory;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlacementIntegrationAction {
        private String title;
        private String description;
        private String route;
        private String actionType; // PRACTICE | INTERVIEW | COMPANIES | COURSES
    }
}
