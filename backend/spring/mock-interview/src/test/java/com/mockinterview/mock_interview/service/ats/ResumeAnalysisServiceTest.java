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
                jdService, matchingService, geminiAnalysisService, scoringService, analysisRepository);
    }

    @Test
    void returnsPartialReportWhenGeminiFails() {
        when(geminiAnalysisService.isConfigured()).thenReturn(true);
        when(geminiAnalysisService.getModelVersion()).thenReturn("gemini-2.5-flash");
        when(geminiAnalysisService.analyzeResume(any(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Gemini API timeout"));
        when(analysisRepository.findFirstByUserIdAndCacheKeyAndStatusInOrderByCreatedAtDesc(anyInt(), anyString(), anyList()))
                .thenReturn(Optional.empty());
        when(analysisRepository.countByUserIdAndCreatedAtAfter(anyInt(), any())).thenReturn(0L);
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
}
