package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.*;
import com.mockinterview.mock_interview.entity.Resume;
import com.mockinterview.mock_interview.entity.ResumeAnalysis;
import com.mockinterview.mock_interview.repository.ResumeAnalysisRepository;
import com.mockinterview.mock_interview.service.ResumeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResumeAnalysisServiceTest {

    @Mock
    private ResumeService resumeService;
    @Mock
    private GeminiAnalysisService geminiAnalysisService;
    @Mock
    private ResumeAnalysisRepository analysisRepository;

    @Mock private ResumeAnalysisQuota quota;
    private ResumeAnalysisService analysisService;

    @BeforeEach
    void setUp() {
        ResumeParserService parserService = new ResumeParserService(new ResumeSectionDetector());
        ResumeFormattingService formattingService = new ResumeFormattingService();
        SkillNormalizationService normService = new SkillNormalizationService();
        normService.loadDictionary();
        SkillExtractionService extractionService = new SkillExtractionService(normService);
        JobDescriptionAnalysisService jdService = new JobDescriptionAnalysisService(normService);
        SkillMatchingService matchingService = new SkillMatchingService(normService, extractionService);
        ATSScoringService scoringService = new ATSScoringService();

        analysisService = new ResumeAnalysisService(
                resumeService, parserService, formattingService, extractionService,
                jdService, matchingService, geminiAnalysisService, scoringService, analysisRepository, quota);
    }

    @Test
    void returnsPartialReportWhenGeminiFails() {
        when(geminiAnalysisService.isConfigured()).thenReturn(true);
        when(geminiAnalysisService.getModelVersion()).thenReturn("gemini-2.5-flash");
        when(geminiAnalysisService.analyzeResume(any(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Gemini API timeout"));
        when(analysisRepository.findFirstByUserIdAndCacheKeyAndStatusInOrderByCreatedAtDesc(anyInt(), anyString(), anyList()))
                .thenReturn(Optional.empty());
        when(analysisRepository.save(any(ResumeAnalysis.class))).thenAnswer(inv -> {
            ResumeAnalysis ra = inv.getArgument(0);
            if (ra.getId() == null) ra.setId(42L);
            return ra;
        });

        ResumeAnalysisRequestDto req = new ResumeAnalysisRequestDto();
        req.setAnalysisMode(AnalysisMode.GENERAL);
        req.setCandidateLevel(CandidateLevel.FRESHER);
        req.setAiConsent(true);
        req.setResumeText("""
                Ananya Rao
                ananya@example.com | 9876543210
                EDUCATION
                B.Tech Computer Science 2025
                SKILLS
                Java, Spring Boot, MySQL
                PROJECTS
                Built an e-commerce REST API using Java and Spring Boot.
                """);

        ResumeAnalysisResponseDto resp = analysisService.analyze(1, req);
        assertEquals(AnalysisStatus.PARTIAL, resp.getStatus());
        assertFalse(resp.isAiUsed());
        assertNotNull(resp.getAtsScore());
        assertTrue(resp.getAtsScore() > 0);
        assertFalse(resp.getUncertainties().isEmpty());
    }

    @Test
    void usesCachedResultForIdenticalRequests() throws Exception {
        ResumeAnalysisResponseDto cachedDto = ResumeAnalysisResponseDto.builder()
                .id(99L)
                .atsScore(84.0)
                .status(AnalysisStatus.COMPLETED)
                .build();
        ResumeAnalysis cachedEntity = new ResumeAnalysis();
        cachedEntity.setId(99L);
        cachedEntity.setAnalysisResult(new tools.jackson.databind.ObjectMapper().writeValueAsString(cachedDto));

        when(geminiAnalysisService.getModelVersion()).thenReturn("gemini-2.5-flash");
        when(analysisRepository.findFirstByUserIdAndCacheKeyAndStatusInOrderByCreatedAtDesc(anyInt(), anyString(), anyList()))
                .thenReturn(Optional.of(cachedEntity));

        ResumeAnalysisRequestDto req = new ResumeAnalysisRequestDto();
        req.setAnalysisMode(AnalysisMode.GENERAL);
        req.setCandidateLevel(CandidateLevel.FRESHER);
        req.setAiConsent(false);
        req.setResumeText("Ananya Rao\nananya@example.com | 9876543210\nSKILLS\nJava, Spring Boot, MySQL, React.js\nPROJECTS\nBuilt web app.");

        ResumeAnalysisResponseDto resp = analysisService.analyze(1, req);
        assertTrue(resp.isCached());
        assertEquals(99L, resp.getId());
        verify(geminiAnalysisService, never()).analyzeResume(any(), any(), any(), any(), any(), any());
    }

    @Test
    void blocksUnauthorizedAccessToOtherUsersAnalysis() {
        when(analysisRepository.findByIdAndUserId(10L, 2)).thenReturn(Optional.empty());
        ResumeValidationException ex = assertThrows(ResumeValidationException.class,
                () -> analysisService.getAnalysis(10L, 2));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void rejectsPromptInjectionAndHallucinatedEvidenceInGeminiParser() {
        GeminiAnalysisService realGemini = new GeminiAnalysisService();
        String fakeJson = """
                {
                  "summary": "Parsed resume.",
                  "skillMatches": [
                    {"requiredSkill":"Kubernetes","resumeSkill":"Kubernetes","matchType":"EXACT","evidence":"Deployed on Kubernetes cluster","section":"PROJECTS","reason":"Found"},
                    {"requiredSkill":"Java","resumeSkill":"Java","matchType":"EXACT","evidence":"Built Java app","section":"PROJECTS","reason":"Found"}
                  ]
                }
                """;
        GeminiAnalysisDto validated = realGemini.parseAndValidate(fakeJson, "Built Java app using MySQL.");
        assertEquals(1, validated.getSkillMatches().size());
        assertEquals("Java", validated.getSkillMatches().get(0).getRequiredSkill());
    }

    @Test
    void rejectsRewriteWithoutExplicitConsent() {
        BulletRewriteRequestDto request = new BulletRewriteRequestDto();
        request.setOriginalBullet("Built a REST API with Java.");
        ResumeValidationException error = assertThrows(ResumeValidationException.class,
                () -> analysisService.rewriteBullet(1, request));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verifyNoInteractions(geminiAnalysisService);
    }

    @Test
    void authorizesResumeBeforeDownloadingOrAnalyzing() {
        ResumeAnalysisRequestDto request = new ResumeAnalysisRequestDto();
        request.setResumeId(10);
        when(resumeService.getOwnedResume(10, 2)).thenThrow(
                new ResumeValidationException("Access denied", HttpStatus.FORBIDDEN, "UNAUTHORIZED_RESUME_ACCESS"));
        ResumeValidationException error = assertThrows(ResumeValidationException.class,
                () -> analysisService.analyze(2, request));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verify(resumeService, never()).downloadResumeBytes(any());
        verifyNoInteractions(geminiAnalysisService, analysisRepository);
    }

    @Test
    void suppressesScoreDifferenceAcrossScoringVersions() {
        storedAnalysis(1L, "1.0");
        storedAnalysis(2L, "2.0");
        AnalysisComparisonResponseDto result = analysisService.compareAnalyses(1L, 2L, 1);
        assertFalse(result.isDirectlyComparable());
        assertNull(result.getScoreDifference());
        assertTrue(result.getCategoryDeltas().isEmpty());
    }

    private void storedAnalysis(long id, String version) {
        ResumeAnalysis entity = new ResumeAnalysis();
        entity.setId(id);
        entity.setScoringVersion(version);
        entity.setAnalysisMode("GENERAL");
        entity.setCandidateLevel("FRESHER");
        entity.setStatus("COMPLETED");
        entity.setAnalysisResult(new tools.jackson.databind.ObjectMapper().writeValueAsString(
                ResumeAnalysisResponseDto.builder().atsScore(80.0).build()));
        when(analysisRepository.findByIdAndUserId(id, 1)).thenReturn(Optional.of(entity));
    }

    @Test
    void rejectsEmptyGeminiResponseAndDropsUngroundedDrafts() {
        GeminiAnalysisService gemini = new GeminiAnalysisService();
        assertThrows(IllegalArgumentException.class, () -> gemini.parseAndValidate("{}", "Built a Java app."));
        GeminiAnalysisDto report = gemini.parseAndValidate("""
                {"summary":"A resume with a project.",
                 "rewrittenBullets":[{"originalText":"Built a Java app","improvedText":"Built a Java app with Kubernetes"}],
                 "educationAnalysis":{"status":"MEETS_REQUIREMENT","evidence":["Bachelor of Science"]},
                 "skillMatches":[{"requiredSkill":"Java","resumeSkill":"Java","evidence":"Built a JavaScript app"}]}
                """, "Built a Java app. Built a JavaScript app.");
        assertTrue(report.getRewrittenBullets().isEmpty());
        assertTrue(report.getSkillMatches().isEmpty());
        assertNull(report.getEducationAnalysis());
    }

    @Test
    void returnsOriginalWhenLiveRewriteWouldAddUnverifiedFacts() {
        GeminiAnalysisService gemini = new GeminiAnalysisService() {
            @Override public boolean isConfigured() {
                return true;
            }

            @Override protected String callGeminiWithRetry(String prompt, Object schema) {
                return """
                        {"improvedText":"Built a Java API and increased revenue by 50%.",
                         "needsMetrics":false,"reason":"Added an impact metric."}
                        """;
            }
        };
        BulletRewriteRequestDto request = new BulletRewriteRequestDto();
        request.setOriginalBullet("Built a Java API.");
        var result = gemini.rewriteBullet(request);
        assertEquals(request.getOriginalBullet(), result.getImprovedText());
        assertFalse(result.isAiGenerated());
    }
}
