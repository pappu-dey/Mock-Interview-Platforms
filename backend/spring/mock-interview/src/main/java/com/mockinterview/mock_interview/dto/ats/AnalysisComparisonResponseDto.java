package com.mockinterview.mock_interview.dto.ats;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnalysisComparisonResponseDto {
    private boolean directlyComparable;
    private String comparabilityNote;

    private AnalysisHistoryItemDto previous;
    private AnalysisHistoryItemDto current;

    private Double previousScore;
    private Double currentScore;
    private Double scoreDifference;

    @Builder.Default
    private List<CategoryDelta> categoryDeltas = new ArrayList<>();

    @Builder.Default
    private List<String> improvedCategories = new ArrayList<>();

    @Builder.Default
    private List<String> attentionCategories = new ArrayList<>();

    @Builder.Default
    private List<String> newlyMatchedSkills = new ArrayList<>();

    @Builder.Default
    private List<String> resolvedFormattingIssues = new ArrayList<>();

    @Builder.Default
    private List<String> remainingRecommendations = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CategoryDelta {
        private String category;
        private double previousScore;
        private double currentScore;
        private double maxScore;
        private double delta;
    }
}
