package com.mockinterview.mock_interview.dto.ats;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GeminiAnalysisDto {
    private String candidateLevel;
    private String targetRole;
    private String summary;
    private List<ExtractedSkill> extractedSkills = new ArrayList<>();
    private JobRequirements jobRequirements = new JobRequirements();
    private List<SkillMatch> skillMatches = new ArrayList<>();
    private List<MissingSkill> missingSkills = new ArrayList<>();
    private List<ProjectAnalysis> projectAnalysis = new ArrayList<>();
    private ExperienceAnalysis experienceAnalysis = new ExperienceAnalysis();
    private EducationAnalysis educationAnalysis = new EducationAnalysis();
    private List<String> eligibilityConcerns = new ArrayList<>();
    private ContentEvaluation contentEvaluation = new ContentEvaluation();
    private List<GrammarIssue> grammarIssues = new ArrayList<>();
    private List<String> strengths = new ArrayList<>();
    private List<String> weaknesses = new ArrayList<>();
    private List<Recommendation> recommendations = new ArrayList<>();
    private List<RewrittenBullet> rewrittenBullets = new ArrayList<>();
    private List<String> recommendedLearningTopics = new ArrayList<>();
    private List<String> uncertainties = new ArrayList<>();

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExtractedSkill {
        private String name;
        private String category;
        private String evidence;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class JobRequirements {
        private List<String> requiredSkills = new ArrayList<>();
        private List<String> preferredSkills = new ArrayList<>();
        private List<String> educationRequirements = new ArrayList<>();
        private List<String> experienceRequirements = new ArrayList<>();
        private List<String> otherEligibilityRequirements = new ArrayList<>();
        private List<String> responsibilities = new ArrayList<>();
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SkillMatch {
        private String requiredSkill;
        private String resumeSkill;
        private String matchType; // EXACT | ALIAS | PARTIAL | SEMANTIC
        private String evidence;
        private String section;
        private String reason;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class MissingSkill {
        private String name;
        private String importance; // REQUIRED | PREFERRED
        private String reason;
        private String recommendation;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ProjectAnalysis {
        private String projectName;
        private String relevance; // HIGH | MEDIUM | LOW
        private List<String> evidence = new ArrayList<>();
        private List<String> strengths = new ArrayList<>();
        private List<String> improvements = new ArrayList<>();
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExperienceAnalysis {
        private String relevance; // HIGH | MEDIUM | LOW | UNKNOWN | NOT_APPLICABLE
        private List<String> evidence = new ArrayList<>();
        private List<String> observations = new ArrayList<>();
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EducationAnalysis {
        private String status; // MEETS_REQUIREMENT | DOES_NOT_MEET | UNKNOWN | NOT_APPLICABLE
        private List<String> evidence = new ArrayList<>();
        private List<String> observations = new ArrayList<>();
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ContentEvaluation {
        private String clarity;
        private String specificity;
        private String actionOrientation;
        private String achievementEvidence;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class GrammarIssue {
        private String originalText;
        private String correctedText;
        private String explanation;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Recommendation {
        private String priority; // CRITICAL | HIGH | MEDIUM | LOW
        private String category;
        private String title;
        private String description;
        private String action;
        private String affectedScoreCategory;
        private String evidence;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RewrittenBullet {
        private String section;
        private String originalText;
        private String improvedText;
        private String reason;
        private boolean needsMetrics;
    }
}
