package com.mockinterview.mock_interview.dto.ats;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FormattingIssueDto {
    private String issueId;
    private String title;
    private String description;
    private IssueSeverity severity;
    private String evidence;
    private String recommendation;
    private boolean compatibilityRisk;
}
