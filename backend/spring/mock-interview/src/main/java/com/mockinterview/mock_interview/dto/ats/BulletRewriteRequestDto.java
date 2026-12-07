package com.mockinterview.mock_interview.dto.ats;

import lombok.Data;

@Data
public class BulletRewriteRequestDto {
    private Long analysisId;
    private Boolean aiConsent;
    private String section;
    private String originalBullet;
    private String targetRole;
    private String jobDescription;
}
