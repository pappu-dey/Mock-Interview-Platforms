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
public class SkillAnalysisDto {

    @Builder.Default
    private List<SkillEvidence> extractedSkills = new ArrayList<>();

    @Builder.Default
    private Map<String, List<String>> categorizedSkills = new LinkedHashMap<>();

    @Builder.Default
    private List<MatchedSkillItem> matchedRequiredSkills = new ArrayList<>();

    @Builder.Default
    private List<MatchedSkillItem> matchedPreferredSkills = new ArrayList<>();

    @Builder.Default
    private List<MatchedSkillItem> partiallyMatchedSkills = new ArrayList<>();

    @Builder.Default
    private List<MissingSkillItem> missingRequiredSkills = new ArrayList<>();

    @Builder.Default
    private List<MissingSkillItem> missingPreferredSkills = new ArrayList<>();

    private double requiredSkillMatchPercentage;
    private double preferredSkillMatchPercentage;
    private double overallSkillMatchPercentage;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SkillEvidence {
        private String canonicalName;
        private String category;
        private String matchedTerm;
        private String section;
        private String evidence;
        private boolean supportedByProjectOrExperience;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MatchedSkillItem {
        private String requiredSkill;
        private String resumeSkill;
        private String importance; // REQUIRED | PREFERRED
        private RequirementStatus status; // MATCHED | PARTIALLY_MATCHED
        private String matchType; // EXACT | ALIAS | PARTIAL | SEMANTIC
        private String section;
        private String evidence;
        private String reason;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MissingSkillItem {
        private String skill;
        private String importance; // REQUIRED | PREFERRED
        private RequirementStatus status; // NOT_FOUND | UNKNOWN
        private String reason;
        private String recommendation;
    }
}
