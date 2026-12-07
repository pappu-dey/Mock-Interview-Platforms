package com.mockinterview.mock_interview.dto.ats;

import lombok.Data;

@Data
public class ResumeAnalysisRequestDto {
    private Integer resumeId;
    private String resumeText;
    private String resumeName;
    private AnalysisMode analysisMode = AnalysisMode.GENERAL;
    private CandidateLevel candidateLevel = CandidateLevel.FRESHER;
    private String targetRole;
    private String companyName;
    private String jobDescription;
    private Boolean aiConsent = Boolean.FALSE;
    private Boolean forceRefresh = Boolean.FALSE;
}
