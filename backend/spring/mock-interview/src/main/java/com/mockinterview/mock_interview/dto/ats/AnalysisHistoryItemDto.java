package com.mockinterview.mock_interview.dto.ats;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnalysisHistoryItemDto {
    private Long id;
    private Integer resumeId;
    private String resumeName;
    private String targetRole;
    private String companyName;
    private AnalysisMode analysisMode;
    private CandidateLevel candidateLevel;
    private Double atsScore;
    private String scoreClassification;
    private AnalysisStatus status;
    private String scoringVersion;
    private String modelVersion;
    private boolean aiUsed;
    private LocalDateTime createdAt;
}
