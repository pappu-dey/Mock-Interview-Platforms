package com.mockinterview.mock_interview.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "resume_analyses",
        indexes = {
                @Index(name = "idx_ra_user_id", columnList = "user_id"),
                @Index(name = "idx_ra_resume_id", columnList = "resume_id"),
                @Index(name = "idx_ra_created_at", columnList = "created_at"),
                @Index(name = "idx_ra_cache_key", columnList = "cache_key")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class ResumeAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Integer userId;

    @Column(name = "resume_id")
    private Integer resumeId;

    @Column(name = "resume_name", length = 255)
    private String resumeName;

    @Column(name = "analysis_mode", nullable = false, length = 32)
    private String analysisMode;

    @Column(name = "candidate_level", nullable = false, length = 32)
    private String candidateLevel;

    @Column(name = "target_role", length = 255)
    private String targetRole;

    @Column(name = "company_name", length = 255)
    private String companyName;

    @Column(name = "job_description", columnDefinition = "TEXT")
    private String jobDescription;

    @Column(name = "ats_score", precision = 5, scale = 2)
    private BigDecimal atsScore;

    @Column(name = "score_classification", length = 64)
    private String scoreClassification;

    @Column(name = "score_breakdown", columnDefinition = "LONGTEXT")
    private String scoreBreakdown;

    @Column(name = "analysis_result", columnDefinition = "LONGTEXT")
    private String analysisResult;

    @Column(name = "resume_hash", length = 64)
    private String resumeHash;

    @Column(name = "cache_key", length = 64)
    private String cacheKey;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "scoring_version", length = 32)
    private String scoringVersion;

    @Column(name = "prompt_version", length = 32)
    private String promptVersion;

    @Column(name = "model_version", length = 64)
    private String modelVersion;

    @Column(name = "ai_used", nullable = false, columnDefinition = "boolean default false")
    private Boolean aiUsed = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
