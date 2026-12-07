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
public class ScoreCategoryDto {
    private String category;
    private double earnedScore;
    private double maxScore;
    private String explanation;
    @Builder.Default
    private List<String> evidence = new ArrayList<>();
    @Builder.Default
    private List<String> issues = new ArrayList<>();
    private boolean evaluated;
}
