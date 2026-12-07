package com.mockinterview.mock_interview.dto.ats;

import lombok.Data;

@Data
public class AnalysisComparisonRequestDto {
    private Long previousAnalysisId;
    private Long currentAnalysisId;
}
