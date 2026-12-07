package com.mockinterview.mock_interview.service.ats;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.mockinterview.mock_interview.dto.ats.*;
import com.mockinterview.mock_interview.entity.Resume;
import com.mockinterview.mock_interview.entity.ResumeAnalysis;
import com.mockinterview.mock_interview.repository.ResumeAnalysisRepository;
import com.mockinterview.mock_interview.service.ResumeService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class ResumeAnalysisService {

    private static final String DISCLAIMER =
            "ATS scores are internal estimates of resume quality and job compatibility, not guarantees of employer screening results.";

    private final ResumeService resumeService;
    private final ResumeParserService parserService;
    private final ResumeFormattingService formattingService;
    private final SkillExtractionService skillExtractionService;
    private final JobDescriptionAnalysisService jdAnalysisService;
    private final SkillMatchingService skillMatchingService;
    private final GeminiAnalysisService geminiAnalysisService;
    private final ATSScoringService scoringService;
    private final ResumeAnalysisRepository analysisRepository;
    private final ResumeAnalysisQuota quota;
    private final Cache<String, ParsedResumeDto> retryParses = Caffeine.newBuilder()
            .maximumSize(32).expireAfterWrite(java.time.Duration.ofMinutes(5)).build();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${resume.analysis.cache-enabled:true}")
    private boolean cacheEnabled = true;

    @Value("${resume.analysis.daily-limit:10}")
    private int dailyLimit = 10;

    @Value("${resume.analysis.scoring-version:2.0}")
    private String scoringVersion = "2.0";

    @Value("${resume.analysis.prompt-version:2.0}")
    private String promptVersion = "2.0";

    @Value("${resume.analysis.skill-dictionary-version:1.0}")
    private String skillDictionaryVersion = "1.0";

    public ResumeAnalysisService(
            ResumeService resumeService,
            ResumeParserService parserService,
            ResumeFormattingService formattingService,
            SkillExtractionService skillExtractionService,
            JobDescriptionAnalysisService jdAnalysisService,
            SkillMatchingService skillMatchingService,
            GeminiAnalysisService geminiAnalysisService,
            ATSScoringService scoringService,
            ResumeAnalysisRepository analysisRepository, ResumeAnalysisQuota quota) {
        this.resumeService = resumeService;
        this.parserService = parserService;
        this.formattingService = formattingService;
        this.skillExtractionService = skillExtractionService;
        this.jdAnalysisService = jdAnalysisService;
        this.skillMatchingService = skillMatchingService;
        this.geminiAnalysisService = geminiAnalysisService;
        this.scoringService = scoringService;
        this.analysisRepository = analysisRepository;
        this.quota = quota;
    }

    @Transactional
    public ResumeAnalysisResponseDto analyze(Integer userId, ResumeAnalysisRequestDto request) {
        quota.lockAnalysis(userId);
        return analyzeRequest(userId, request);
    }

    private ResumeAnalysisResponseDto analyzeRequest(Integer userId, ResumeAnalysisRequestDto request) {
        AnalysisMode mode = request.getAnalysisMode() != null ? request.getAnalysisMode() : AnalysisMode.GENERAL;
        CandidateLevel level = request.getCandidateLevel() != null ? request.getCandidateLevel() : CandidateLevel.FRESHER;

        if (mode == AnalysisMode.JOB_SPECIFIC
                && (request.getJobDescription() == null || request.getJobDescription().isBlank())) {
            throw new ResumeValidationException(
                    "Job description is required for Job Description Analysis.",
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_JOB_DESCRIPTION"
            );
        }

        validateLength(request.getResumeText(), 40000);
        validateLength(request.getJobDescription(), 12000);
        validateLength(request.getResumeName(), 255);
        validateLength(request.getTargetRole(), 255);
        validateLength(request.getCompanyName(), 255);
        if (mode == AnalysisMode.JOB_SPECIFIC && (request.getTargetRole() == null || request.getTargetRole().isBlank())) {
            throw new ResumeValidationException("Enter the target job role.", HttpStatus.BAD_REQUEST, "TARGET_ROLE_REQUIRED");
        }

        List<String> stages = new ArrayList<>();
        stages.add("Validating resume");

        byte[] bytes = null;
        String resumeName;
        Integer resumeId = request.getResumeId();
        String resumeHash;

        if (resumeId != null) {
            Resume resume = resumeService.getOwnedResume(resumeId, userId);
            bytes = resumeService.downloadResumeBytes(resume);
            resumeName = resume.getFileName() != null ? resume.getFileName() : "Uploaded Resume #" + resumeId;
            resumeHash = ResumeParserService.sha256Bytes(bytes);
        } else if (request.getResumeText() != null && !request.getResumeText().isBlank()) {
            resumeName = request.getResumeName() != null && !request.getResumeName().isBlank()
                    ? request.getResumeName() : "Pasted Resume";
            resumeHash = ResumeParserService.sha256(request.getResumeText());
        } else {
            throw new ResumeValidationException(
                    "Please select an uploaded resume or provide resume text.",
                    HttpStatus.BAD_REQUEST,
                    "RESUME_REQUIRED"
            );
        }

        String normalizedTargetRole = request.getTargetRole() != null ? request.getTargetRole().trim() : "";
        String normalizedJd = request.getJobDescription() != null
                ? normalizeJobDescription(request.getJobDescription())
                : "";
        boolean aiConsent = Boolean.TRUE.equals(request.getAiConsent());
        String modelVer = geminiAnalysisService.getModelVersion();

        String cacheKey = buildCacheKey(resumeHash, normalizedJd, normalizedTargetRole, mode, level, aiConsent, modelVer, resumeId, resumeName, request.getCompanyName());

        if (cacheEnabled && !Boolean.TRUE.equals(request.getForceRefresh())) {
            Optional<ResumeAnalysis> cached = analysisRepository
                    .findFirstByUserIdAndCacheKeyAndStatusInOrderByCreatedAtDesc(
                            userId, cacheKey, aiConsent ? List.of(AnalysisStatus.COMPLETED.name())
                                    : List.of(AnalysisStatus.COMPLETED.name(), AnalysisStatus.PARTIAL.name()));
            if (cached.isPresent()) {
                try {
                    ResumeAnalysisResponseDto dto = objectMapper.readValue(
                            cached.get().getAnalysisResult(), ResumeAnalysisResponseDto.class);
                    dto.setCached(true);
                    return dto;
                } catch (Exception ignored) {
                }
            }
        }

        quota.consumeAnalysis(userId, dailyLimit);

        stages.add("Extracting resume content");
        String retryKey = userId + ":" + cacheKey;
        ParsedResumeDto parsed = aiConsent ? retryParses.getIfPresent(retryKey) : null;
        if (parsed == null) {
            parsed = bytes != null ? parserService.parseBytes(bytes, resumeName)
                    : parserService.parseRawText(request.getResumeText(), resumeName);
        }

        stages.add("Analyzing skills and formatting");
        List<FormattingIssueDto> formattingIssues = formattingService.analyzeFormatting(parsed, level);
        List<SkillAnalysisDto.SkillEvidence> extractedSkills = skillExtractionService.extractSkills(parsed);

        GeminiAnalysisDto aiResult = null;
        boolean aiUsed = false;
        AnalysisStatus finalStatus = AnalysisStatus.COMPLETED;
        List<String> extraUncertainties = new ArrayList<>();

        if (aiConsent) {
            stages.add("Running AI analysis");
            if (geminiAnalysisService.isConfigured()) {
                try {
                    aiResult = geminiAnalysisService.analyzeResume(
                            mode, level, parsed, extractedSkills, normalizedTargetRole, request.getJobDescription());
                    aiUsed = true;
                } catch (Exception e) {
                    finalStatus = AnalysisStatus.PARTIAL;
                    extraUncertainties.add("AI analysis is temporarily unavailable. This report contains the local rule-based estimate.");
                }
            } else {
                finalStatus = AnalysisStatus.PARTIAL;
                extraUncertainties.add("Gemini API key is not configured on the server. Showing deterministic rule-based evaluation.");
            }
        } else {
            extraUncertainties.add("External AI processing was not enabled; completed local rule-based ATS analysis.");
        }

        GeminiAnalysisDto.JobRequirements jobReqs = mode == AnalysisMode.JOB_SPECIFIC
                ? jdAnalysisService.extractRequirements(request.getJobDescription(), aiResult != null ? aiResult.getJobRequirements() : null)
                : new GeminiAnalysisDto.JobRequirements();

        SkillAnalysisDto skillAnalysis = skillMatchingService.matchSkills(
                parsed,
                extractedSkills,
                jobReqs,
                aiResult != null ? aiResult.getSkillMatches() : List.of());

        stages.add("Calculating ATS score");
        ATSScoringService.ScoringResult scoringResult = mode == AnalysisMode.JOB_SPECIFIC
                ? scoringService.scoreJobSpecific(parsed, level, formattingIssues, skillAnalysis, jobReqs, aiResult)
                : scoringService.scoreGeneral(parsed, level, formattingIssues, skillAnalysis, aiResult);

        if (mode == AnalysisMode.JOB_SPECIFIC && scoringResult.breakdown().stream()
                .anyMatch(category -> !category.isEvaluated()
                        && category.getExplanation().startsWith("The job states"))) {
            finalStatus = AnalysisStatus.PARTIAL;
            extraUncertainties.add("Education requirements could not be evaluated from the available evidence.");
        }
        stages.add("Preparing report");

        List<ResumeAnalysisResponseDto.EligibilityCheckItem> eligibilityChecks =
                buildEligibilityChecks(mode, parsed, jobReqs, skillAnalysis, aiResult);

        List<ResumeAnalysisResponseDto.RecommendationItem> recommendations =
                buildRecommendations(formattingIssues, skillAnalysis, aiResult);

        List<ResumeAnalysisResponseDto.PlacementIntegrationAction> integrationActions =
                buildIntegrationActions(skillAnalysis, request.getCompanyName());

        List<String> allUncertainties = new ArrayList<>(extraUncertainties);
        if (aiResult != null && aiResult.getUncertainties() != null) {
            allUncertainties.addAll(aiResult.getUncertainties());
        }

        String summary = (aiResult != null && aiResult.getSummary() != null && !aiResult.getSummary().isBlank())
                ? aiResult.getSummary()
                : buildRuleBasedSummary(mode, scoringResult, skillAnalysis, formattingIssues);

        ResumeAnalysis entity = new ResumeAnalysis();
        entity.setUserId(userId);
        entity.setResumeId(resumeId);
        entity.setResumeName(resumeName);
        entity.setAnalysisMode(mode.name());
        entity.setCandidateLevel(level.name());
        entity.setTargetRole(normalizedTargetRole.isBlank() ? "General Role" : normalizedTargetRole);
        entity.setCompanyName(request.getCompanyName());
        entity.setJobDescription(mode == AnalysisMode.JOB_SPECIFIC ? request.getJobDescription() : null);
        entity.setAtsScore(BigDecimal.valueOf(scoringResult.totalScore()));
        entity.setScoreClassification(scoringResult.classification());
        entity.setResumeHash(resumeHash);
        entity.setCacheKey(cacheKey);
        entity.setStatus(finalStatus.name());
        entity.setScoringVersion(scoringVersion);
        entity.setPromptVersion(promptVersion);
        entity.setModelVersion(aiUsed ? modelVer : "rule-based");
        entity.setAiUsed(aiUsed);

        ResumeAnalysisResponseDto responseDto = ResumeAnalysisResponseDto.builder()
                .resumeId(resumeId)
                .resumeName(resumeName)
                .analysisMode(mode)
                .candidateLevel(level)
                .targetRole(entity.getTargetRole())
                .companyName(entity.getCompanyName())
                .status(finalStatus)
                .aiUsed(aiUsed)
                .cached(false)
                .atsScore(scoringResult.totalScore())
                .scoreClassification(scoringResult.classification())
                .scoringVersion(scoringVersion)
                .promptVersion(promptVersion)
                .modelVersion(entity.getModelVersion())
                .summary(summary)
                .disclaimer(DISCLAIMER)
                .scoreBreakdown(scoringResult.breakdown())
                .parsedResume(ResumeAnalysisResponseDto.ParsedResumeSummary.builder()
                        .pageCount(parsed.getPageCount())
                        .wordCount(parsed.getWordCount())
                        .detectedMimeType(parsed.getDetectedMimeType())
                        .hasEmail(parsed.getEmail() != null)
                        .hasPhone(parsed.getPhone() != null)
                        .hasLinkedin(parsed.getLinkedinUrl() != null)
                        .hasGithub(parsed.getGithubUrl() != null)
                        .hasPortfolio(parsed.getPortfolioUrl() != null)
                        .location(parsed.getLocation())
                        .detectedSections(parsed.getDetectedSectionNames())
                        .build())
                .formattingIssues(formattingIssues)
                .skillAnalysis(skillAnalysis)
                .eligibilityChecks(eligibilityChecks)
                .eligibilityConcerns(aiResult != null ? aiResult.getEligibilityConcerns() : List.of())
                .contentEvaluation(aiResult != null ? aiResult.getContentEvaluation() : null)
                .grammarIssues(aiResult != null ? aiResult.getGrammarIssues() : List.of())
                .projectAnalysis(aiResult != null ? aiResult.getProjectAnalysis() : List.of())
                .experienceAnalysis(aiResult != null ? aiResult.getExperienceAnalysis() : null)
                .educationAnalysis(aiResult != null ? aiResult.getEducationAnalysis() : null)
                .strengths(aiResult != null && !aiResult.getStrengths().isEmpty() ? aiResult.getStrengths() : buildRuleStrengths(parsed, skillAnalysis))
                .weaknesses(aiResult != null && !aiResult.getWeaknesses().isEmpty() ? aiResult.getWeaknesses() : buildRuleWeaknesses(formattingIssues, skillAnalysis))
                .recommendations(recommendations)
                .rewrittenBullets(aiResult != null ? aiResult.getRewrittenBullets() : List.of())
                .recommendedLearningTopics(aiResult != null ? aiResult.getRecommendedLearningTopics() : List.of())
                .integrationActions(integrationActions)
                .uncertainties(allUncertainties)
                .processingStages(stages)
                .createdAt(LocalDateTime.now())
                .build();

        ResumeAnalysis saved = analysisRepository.save(entity);
        responseDto.setId(saved.getId());
        responseDto.setCreatedAt(saved.getCreatedAt());

        try {
            saved.setScoreBreakdown(objectMapper.writeValueAsString(scoringResult.breakdown()));
            saved.setAnalysisResult(objectMapper.writeValueAsString(responseDto));
            analysisRepository.save(saved);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize analysis result", e);
        }

        if (aiConsent && finalStatus == AnalysisStatus.PARTIAL && !aiUsed) {
            retryParses.put(retryKey, parsed);
        } else {
            retryParses.invalidate(retryKey);
        }
        return responseDto;
    }

    public ResumeAnalysisResponseDto getAnalysis(Long analysisId, Integer userId) {
        ResumeAnalysis entity = analysisRepository.findByIdAndUserId(analysisId, userId)
                .orElseThrow(() -> new ResumeValidationException(
                        "Analysis report not found.", HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND"));
        try {
            return objectMapper.readValue(entity.getAnalysisResult(), ResumeAnalysisResponseDto.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to read stored analysis report", e);
        }
    }

    public Map<String, Object> getAnalysisStatus(Long analysisId, Integer userId) {
        ResumeAnalysis entity = analysisRepository.findByIdAndUserId(analysisId, userId)
                .orElseThrow(() -> new ResumeValidationException(
                        "Analysis report not found.", HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND"));
        return Map.of(
                "id", entity.getId(),
                "status", entity.getStatus(),
                "atsScore", entity.getAtsScore() != null ? entity.getAtsScore() : 0,
                "updatedAt", entity.getUpdatedAt()
        );
    }

    public Page<AnalysisHistoryItemDto> getHistory(Integer userId, int page, int size) {
        Page<ResumeAnalysis> results = analysisRepository.findByUserIdOrderByCreatedAtDesc(
                userId, PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size))));
        return results.map(this::toHistoryItem);
    }

    @Transactional
    public void deleteAnalysis(Long analysisId, Integer userId) {
        ResumeAnalysis entity = analysisRepository.findByIdAndUserId(analysisId, userId)
                .orElseThrow(() -> new ResumeValidationException(
                        "Analysis report not found.", HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND"));
        analysisRepository.delete(entity);
        retryParses.invalidate(userId + ":" + entity.getCacheKey());
    }

    public AnalysisComparisonResponseDto compareAnalyses(Long previousId, Long currentId, Integer userId) {
        ResumeAnalysis prevEntity = analysisRepository.findByIdAndUserId(previousId, userId)
                .orElseThrow(() -> new ResumeValidationException("Previous analysis not found.", HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND"));
        ResumeAnalysis currEntity = analysisRepository.findByIdAndUserId(currentId, userId)
                .orElseThrow(() -> new ResumeValidationException("Current analysis not found.", HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND"));

        ResumeAnalysisResponseDto prev = getAnalysis(previousId, userId);
        ResumeAnalysisResponseDto curr = getAnalysis(currentId, userId);

        boolean sameMode = Objects.equals(prevEntity.getAnalysisMode(), currEntity.getAnalysisMode());
        boolean sameVersion = Objects.equals(prevEntity.getScoringVersion(), currEntity.getScoringVersion());
        boolean sameJd = Objects.equals(
                normalizeJobDescription(prevEntity.getJobDescription()),
                normalizeJobDescription(currEntity.getJobDescription())
        );
        boolean comparable = sameMode && sameVersion
                && Objects.equals(prevEntity.getCandidateLevel(), currEntity.getCandidateLevel())
                && Objects.equals(prevEntity.getModelVersion(), currEntity.getModelVersion())
                && Objects.equals(prevEntity.getPromptVersion(), currEntity.getPromptVersion())
                && Objects.equals(prevEntity.getStatus(), currEntity.getStatus())
                && AnalysisStatus.COMPLETED.name().equals(prevEntity.getStatus())
                && prev.getAtsScore() != null && curr.getAtsScore() != null
                && ("GENERAL".equals(prevEntity.getAnalysisMode())
                    || (sameJd && Objects.equals(prevEntity.getTargetRole(), currEntity.getTargetRole())));

        String note = comparable
                ? "These reports use comparable scoring criteria."
                : "These reports use different scoring criteria or have incomplete scores. A direct score difference is unavailable.";

        Map<String, ScoreCategoryDto> prevCats = new LinkedHashMap<>();
        if (prev.getScoreBreakdown() != null) {
            prev.getScoreBreakdown().forEach(c -> prevCats.put(c.getCategory(), c));
        }

        List<AnalysisComparisonResponseDto.CategoryDelta> deltas = new ArrayList<>();
        List<String> improved = new ArrayList<>();
        List<String> attention = new ArrayList<>();

        if (comparable && curr.getScoreBreakdown() != null) {
            for (ScoreCategoryDto currCat : curr.getScoreBreakdown()) {
                ScoreCategoryDto prevCat = prevCats.get(currCat.getCategory());
                if (prevCat == null || !prevCat.isEvaluated() || !currCat.isEvaluated()
                        || prevCat.getMaxScore() != currCat.getMaxScore()) continue;
                double pScore = prevCat.getEarnedScore();
                double delta = Math.round((currCat.getEarnedScore() - pScore) * 10.0) / 10.0;
                deltas.add(AnalysisComparisonResponseDto.CategoryDelta.builder()
                        .category(currCat.getCategory())
                        .previousScore(pScore)
                        .currentScore(currCat.getEarnedScore())
                        .maxScore(currCat.getMaxScore())
                        .delta(delta)
                        .build());
                if (delta > 0.5) improved.add(currCat.getCategory());
                else if (delta < -0.5) attention.add(currCat.getCategory());
            }
        }

        Set<String> prevMatched = new HashSet<>();
        if (prev.getSkillAnalysis() != null) {
            prev.getSkillAnalysis().getMatchedRequiredSkills().forEach(s -> prevMatched.add(s.getRequiredSkill()));
            prev.getSkillAnalysis().getExtractedSkills().forEach(s -> prevMatched.add(s.getCanonicalName()));
        }
        List<String> newlyMatched = new ArrayList<>();
        if (curr.getSkillAnalysis() != null) {
            curr.getSkillAnalysis().getMatchedRequiredSkills().forEach(s -> {
                if (!prevMatched.contains(s.getRequiredSkill())) newlyMatched.add(s.getRequiredSkill());
            });
            if (newlyMatched.isEmpty()) {
                curr.getSkillAnalysis().getExtractedSkills().forEach(s -> {
                    if (!prevMatched.contains(s.getCanonicalName())) newlyMatched.add(s.getCanonicalName());
                });
            }
        }

        Set<String> currIssueIds = new HashSet<>();
        if (curr.getFormattingIssues() != null) {
            curr.getFormattingIssues().forEach(i -> currIssueIds.add(i.getIssueId()));
        }
        List<String> resolvedIssues = new ArrayList<>();
        if (prev.getFormattingIssues() != null) {
            prev.getFormattingIssues().forEach(i -> {
                if (!currIssueIds.contains(i.getIssueId())) resolvedIssues.add(i.getTitle());
            });
        }

        List<String> remainingRecs = curr.getRecommendations() != null
                ? curr.getRecommendations().stream().map(ResumeAnalysisResponseDto.RecommendationItem::getTitle).limit(5).toList()
                : List.of();

        double prevScore = prev.getAtsScore() != null ? prev.getAtsScore() : 0.0;
        double currScore = curr.getAtsScore() != null ? curr.getAtsScore() : 0.0;

        return AnalysisComparisonResponseDto.builder()
                .directlyComparable(comparable)
                .comparabilityNote(note)
                .previous(toHistoryItem(prevEntity))
                .current(toHistoryItem(currEntity))
                .previousScore(prev.getAtsScore())
                .currentScore(curr.getAtsScore())
                .scoreDifference(comparable ? Math.round((currScore - prevScore) * 10.0) / 10.0 : null)
                .categoryDeltas(deltas)
                .improvedCategories(improved)
                .attentionCategories(attention)
                .newlyMatchedSkills(newlyMatched)
                .resolvedFormattingIssues(resolvedIssues)
                .remainingRecommendations(remainingRecs)
                .build();
    }

    public BulletRewriteResponseDto rewriteBullet(Integer userId, BulletRewriteRequestDto request) {
        if (request.getOriginalBullet() == null || request.getOriginalBullet().isBlank()) {
            throw new ResumeValidationException("Original bullet point text is required.", HttpStatus.BAD_REQUEST, "EMPTY_BULLET");
        }
        if (request.getAnalysisId() != null) {
            analysisRepository.findByIdAndUserId(request.getAnalysisId(), userId)
                    .orElseThrow(() -> new ResumeValidationException("Analysis not found.", HttpStatus.NOT_FOUND, "ANALYSIS_NOT_FOUND"));
        }
        if (!Boolean.TRUE.equals(request.getAiConsent())) {
            throw new ResumeValidationException("Consent is required to send the bullet to Gemini.", HttpStatus.BAD_REQUEST, "AI_CONSENT_REQUIRED");
        }
        validateLength(request.getOriginalBullet(), 600);
        validateLength(request.getSection(), 80);
        validateLength(request.getTargetRole(), 255);
        quota.consumeRewrite(userId, dailyLimit);
        try {
            return geminiAnalysisService.rewriteBullet(request);
        } catch (RuntimeException ex) {
            throw new ResumeValidationException("The rewrite service is temporarily unavailable.", HttpStatus.BAD_GATEWAY, "AI_REWRITE_UNAVAILABLE");
        }
    }

    private String buildCacheKey(
            String resumeHash, String jd, String role,
            AnalysisMode mode, CandidateLevel level, boolean aiConsent, String modelVer,
            Integer resumeId, String resumeName, String companyName) {
        String raw = objectMapper.writeValueAsString(List.of(
                "2", String.valueOf(resumeId), resumeName, Objects.toString(companyName, ""),
                resumeHash, jd, role.toLowerCase(Locale.ROOT),
                mode.name(), level.name(),
                scoringVersion, promptVersion,
                aiConsent ? modelVer : "rule-only",
                skillDictionaryVersion, scoringService.scoringConfiguration(), String.valueOf(aiConsent)));
        return ResumeParserService.sha256(raw);
    }

    private String normalizeJobDescription(String description) {
        return description == null ? "" : description.strip().replace("\r\n", "\n")
                .replace('\r', '\n').replaceAll("[ \t]+", " ");
    }

    private void validateLength(String value, int limit) {
        if (value != null && value.length() > limit) {
            throw new ResumeValidationException("A request field exceeds its character limit of " + limit + ".",
                    HttpStatus.BAD_REQUEST, "INPUT_TOO_LONG");
        }
    }

    private AnalysisHistoryItemDto toHistoryItem(ResumeAnalysis e) {
        return AnalysisHistoryItemDto.builder()
                .id(e.getId())
                .resumeId(e.getResumeId())
                .resumeName(e.getResumeName())
                .targetRole(e.getTargetRole())
                .companyName(e.getCompanyName())
                .analysisMode(AnalysisMode.valueOf(e.getAnalysisMode()))
                .candidateLevel(CandidateLevel.valueOf(e.getCandidateLevel()))
                .atsScore(e.getAtsScore() != null ? e.getAtsScore().doubleValue() : null)
                .scoreClassification(e.getScoreClassification())
                .status(AnalysisStatus.valueOf(e.getStatus()))
                .scoringVersion(e.getScoringVersion())
                .modelVersion(e.getModelVersion())
                .aiUsed(Boolean.TRUE.equals(e.getAiUsed()))
                .createdAt(e.getCreatedAt())
                .build();
    }

    private List<ResumeAnalysisResponseDto.EligibilityCheckItem> buildEligibilityChecks(
            AnalysisMode mode, ParsedResumeDto parsed,
            GeminiAnalysisDto.JobRequirements jobReqs, SkillAnalysisDto skills, GeminiAnalysisDto ai) {

        if (mode != AnalysisMode.JOB_SPECIFIC) return List.of();
        List<ResumeAnalysisResponseDto.EligibilityCheckItem> list = new ArrayList<>();

        // Education
        if (jobReqs.getEducationRequirements() != null && !jobReqs.getEducationRequirements().isEmpty()) {
            String eduStatus = ai != null && ai.getEducationAnalysis() != null ? ai.getEducationAnalysis().getStatus() : "UNKNOWN";
            RequirementStatus rs = "MEETS_REQUIREMENT".equalsIgnoreCase(eduStatus) ? RequirementStatus.MATCHED
                    : "DOES_NOT_MEET".equalsIgnoreCase(eduStatus) ? RequirementStatus.DOES_NOT_MEET
                    : (parsed.getSections().containsKey("EDUCATION") ? RequirementStatus.UNKNOWN : RequirementStatus.NOT_FOUND);
            list.add(ResumeAnalysisResponseDto.EligibilityCheckItem.builder()
                    .requirement(String.join("; ", jobReqs.getEducationRequirements()))
                    .category("EDUCATION")
                    .status(rs)
                    .label(labelFor(rs))
                    .details(ai != null && ai.getEducationAnalysis() != null && ai.getEducationAnalysis().getObservations() != null
                            && !ai.getEducationAnalysis().getObservations().isEmpty()
                            ? String.join(" ", ai.getEducationAnalysis().getObservations())
                            : "Compare your degree/stream with the stated qualification.")
                    .build());
        } else {
            list.add(ResumeAnalysisResponseDto.EligibilityCheckItem.builder()
                    .requirement("Education qualification")
                    .category("EDUCATION")
                    .status(RequirementStatus.NOT_APPLICABLE)
                    .label("Not applicable")
                    .details("No explicit education requirement found in the job description.")
                    .build());
        }

        // Experience
        if (jobReqs.getExperienceRequirements() != null && !jobReqs.getExperienceRequirements().isEmpty()) {
            RequirementStatus rs = RequirementStatus.UNKNOWN;
            list.add(ResumeAnalysisResponseDto.EligibilityCheckItem.builder()
                    .requirement(String.join("; ", jobReqs.getExperienceRequirements()))
                    .category("EXPERIENCE")
                    .status(rs)
                    .label(labelFor(rs))
                    .details("Verify your total years of relevant experience against the role's requirement.")
                    .build());
        }

        for (String qualification : jobReqs.getOtherEligibilityRequirements()) {
            list.add(ResumeAnalysisResponseDto.EligibilityCheckItem.builder()
                    .requirement(qualification)
                    .category("QUALIFICATION")
                    .status(RequirementStatus.UNKNOWN)
                    .label(labelFor(RequirementStatus.UNKNOWN))
                    .details("Check the stated qualification against your application materials.")
                    .build());
        }

        for (SkillAnalysisDto.MatchedSkillItem skill : skills.getMatchedRequiredSkills()) {
            list.add(ResumeAnalysisResponseDto.EligibilityCheckItem.builder()
                    .requirement(skill.getRequiredSkill()).category("MANDATORY_SKILL")
                    .status(RequirementStatus.MATCHED).label(labelFor(RequirementStatus.MATCHED))
                    .details(skill.getEvidence()).build());
        }
        for (SkillAnalysisDto.MatchedSkillItem skill : skills.getPartiallyMatchedSkills()) {
            if (!"REQUIRED".equals(skill.getImportance())) continue;
            list.add(ResumeAnalysisResponseDto.EligibilityCheckItem.builder()
                    .requirement(skill.getRequiredSkill()).category("MANDATORY_SKILL")
                    .status(RequirementStatus.PARTIALLY_MATCHED).label(labelFor(RequirementStatus.PARTIALLY_MATCHED))
                    .details(skill.getEvidence()).build());
        }
        for (SkillAnalysisDto.MissingSkillItem skill : skills.getMissingRequiredSkills()) {
            list.add(ResumeAnalysisResponseDto.EligibilityCheckItem.builder()
                    .requirement(skill.getSkill()).category("MANDATORY_SKILL")
                    .status(RequirementStatus.NOT_FOUND).label("Not found in resume")
                    .details(skill.getReason()).build());
        }

        return list;
    }

    private String labelFor(RequirementStatus s) {
        return switch (s) {
            case MATCHED -> "Meets requirement";
            case PARTIALLY_MATCHED -> "Partially matched";
            case DOES_NOT_MEET -> "Does not meet stated requirement";
            case NOT_APPLICABLE -> "Not applicable";
            default -> "Insufficient information";
        };
    }

    private List<ResumeAnalysisResponseDto.RecommendationItem> buildRecommendations(
            List<FormattingIssueDto> issues, SkillAnalysisDto skills, GeminiAnalysisDto ai) {
        List<ResumeAnalysisResponseDto.RecommendationItem> recs = new ArrayList<>();

        for (FormattingIssueDto issue : issues) {
            if (issue.getSeverity() == IssueSeverity.CRITICAL || issue.getSeverity() == IssueSeverity.WARNING) {
                recs.add(ResumeAnalysisResponseDto.RecommendationItem.builder()
                        .priority(issue.getSeverity() == IssueSeverity.CRITICAL ? RecommendationPriority.CRITICAL : RecommendationPriority.HIGH)
                        .category("FORMATTING")
                        .title(issue.getTitle())
                        .issue(issue.getDescription())
                        .whyItMatters("ATS parseability directly affects whether automated systems can read your skills and sections.")
                        .evidence(issue.getEvidence())
                        .howToFix(issue.getRecommendation())
                        .affectedScoreCategory("ATS Parseability")
                        .build());
            }
        }

        if (!skills.getMissingRequiredSkills().isEmpty()) {
            String missingNames = skills.getMissingRequiredSkills().stream()
                    .map(SkillAnalysisDto.MissingSkillItem::getSkill).limit(5).reduce((a, b) -> a + ", " + b).orElse("");
            recs.add(ResumeAnalysisResponseDto.RecommendationItem.builder()
                    .priority(RecommendationPriority.HIGH)
                    .category("SKILLS")
                    .title("Address missing required job skills")
                    .issue("Required skills not found in resume: " + missingNames)
                    .whyItMatters("Required skills carry the highest weight (35%) in job-specific ATS matching.")
                    .evidence("Not detected in current resume text.")
                    .howToFix("If you genuinely possess any of these skills, add them with project evidence; otherwise build a focused project or practice them.")
                    .affectedScoreCategory("Required Skills Matching")
                    .build());
        }

        if (ai != null && ai.getRecommendations() != null) {
            for (GeminiAnalysisDto.Recommendation r : ai.getRecommendations()) {
                RecommendationPriority prio = RecommendationPriority.MEDIUM;
                try {
                    if (r.getPriority() != null) prio = RecommendationPriority.valueOf(r.getPriority().toUpperCase(Locale.ROOT));
                } catch (Exception ignored) {}
                recs.add(ResumeAnalysisResponseDto.RecommendationItem.builder()
                        .priority(prio)
                        .category(r.getCategory() != null ? r.getCategory() : "CONTENT")
                        .title(r.getTitle())
                        .issue(r.getDescription())
                        .whyItMatters("Improves recruiter readability and ATS alignment.")
                        .evidence(r.getEvidence() != null ? r.getEvidence() : "Based on resume content review.")
                        .howToFix(r.getAction())
                        .affectedScoreCategory(r.getAffectedScoreCategory() != null ? r.getAffectedScoreCategory() : "Content Quality")
                        .build());
            }
        }

        return recs;
    }

    private List<ResumeAnalysisResponseDto.PlacementIntegrationAction> buildIntegrationActions(
            SkillAnalysisDto skills, String companyName) {
        List<ResumeAnalysisResponseDto.PlacementIntegrationAction> actions = new ArrayList<>();
        Set<String> missingLower = new HashSet<>();
        skills.getMissingRequiredSkills().forEach(s -> missingLower.add(s.getSkill().toLowerCase(Locale.ROOT)));
        skills.getMissingPreferredSkills().forEach(s -> missingLower.add(s.getSkill().toLowerCase(Locale.ROOT)));

        if (missingLower.contains("sql") || missingLower.contains("mysql") || missingLower.contains("postgresql")
                || missingLower.contains("java") || missingLower.contains("data structures and algorithms")) {
            actions.add(ResumeAnalysisResponseDto.PlacementIntegrationAction.builder()
                    .title("Practice Missing Technical Skills")
                    .description("Sharpen Java, SQL, and DSA concepts in the interactive Practice module.")
                    .route("/practice")
                    .actionType("PRACTICE")
                    .build());
        }

        actions.add(ResumeAnalysisResponseDto.PlacementIntegrationAction.builder()
                .title("Start Mock Interview")
                .description("Practice answering technical and project-based questions in a live mock session.")
                .route("/interview")
                .actionType("INTERVIEW")
                .build());

        if (companyName != null && !companyName.isBlank()) {
            actions.add(ResumeAnalysisResponseDto.PlacementIntegrationAction.builder()
                    .title("Explore " + companyName + " Prep")
                    .description("Review company-specific hiring processes and interview topics.")
                    .route("/companies")
                    .actionType("COMPANIES")
                    .build());
        }

        actions.add(ResumeAnalysisResponseDto.PlacementIntegrationAction.builder()
                .title("View Learning Courses")
                .description("Explore structured preparation tracks to close skill gaps.")
                .route("/courses")
                .actionType("COURSES")
                .build());

        return actions;
    }

    private String buildRuleBasedSummary(
            AnalysisMode mode, ATSScoringService.ScoringResult score,
            SkillAnalysisDto skills, List<FormattingIssueDto> issues) {
        long criticalCount = issues.stream().filter(i -> i.getSeverity() == IssueSeverity.CRITICAL).count();
        if (mode == AnalysisMode.JOB_SPECIFIC) {
            return String.format(
                    "Rule-based Job-Specific ATS rating: %.1f/100 (%s). Matched %d required skill(s) with %.1f%% required-skill alignment and %d critical formatting issue(s).",
                    score.totalScore(), score.classification(),
                    skills.getMatchedRequiredSkills().size(), skills.getRequiredSkillMatchPercentage(), criticalCount);
        }
        return String.format(
                "Rule-based General ATS rating: %.1f/100 (%s). Extracted %d normalized skills and detected %d critical formatting issue(s).",
                score.totalScore(), score.classification(), skills.getExtractedSkills().size(), criticalCount);
    }

    private List<String> buildRuleStrengths(ParsedResumeDto parsed, SkillAnalysisDto skills) {
        List<String> list = new ArrayList<>();
        if (parsed.getEmail() != null && parsed.getPhone() != null) {
            list.add("Accessible plain-text contact information (email and phone) detected.");
        }
        if (skills.getExtractedSkills().size() >= 5) {
            list.add("Clear technical skill coverage (" + skills.getExtractedSkills().size() + " normalized skills identified).");
        }
        if (parsed.getDetectedSectionNames().contains("PROJECTS")) {
            list.add("Includes dedicated Projects section.");
        }
        return list;
    }

    private List<String> buildRuleWeaknesses(List<FormattingIssueDto> issues, SkillAnalysisDto skills) {
        List<String> list = new ArrayList<>();
        issues.stream().filter(i -> i.getSeverity() != IssueSeverity.INFORMATIONAL)
                .limit(3)
                .forEach(i -> list.add(i.getTitle()));
        if (!skills.getMissingRequiredSkills().isEmpty()) {
            list.add("Missing " + skills.getMissingRequiredSkills().size() + " required skill(s) from the job description.");
        }
        return list;
    }
}
