package com.mockinterview.mock_interview.dto.ats;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulletRewriteResponseDto {
    private String section;
    private String originalText;
    private String improvedText;
    private String reason;
    private boolean needsMetrics;
    private boolean aiGenerated;
}
