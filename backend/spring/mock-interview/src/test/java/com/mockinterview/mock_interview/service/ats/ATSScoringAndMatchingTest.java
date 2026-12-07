package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ATSScoringAndMatchingTest {

    private ResumeParserService parserService;
    private ResumeFormattingService formattingService;
    private SkillNormalizationService normalizationService;
    private SkillExtractionService extractionService;
    private JobDescriptionAnalysisService jdService;
    private SkillMatchingService matchingService;
    private ATSScoringService scoringService;

    @BeforeEach
    void setUp() {
        parserService = new ResumeParserService(new ResumeSectionDetector());
        formattingService = new ResumeFormattingService();
        normalizationService = new SkillNormalizationService();
        normalizationService.loadDictionary();
        extractionService = new SkillExtractionService(normalizationService);
        jdService = new JobDescriptionAnalysisService(normalizationService);
        matchingService = new SkillMatchingService(normalizationService, extractionService);
        scoringService = new ATSScoringService();
    }

    @Test
    void evaluatesFresherWithStrongProjectsFairly() {
        String resume = """
                Rohan Verma
                rohan.verma@example.com | +91 9876543210 | linkedin.com/in/rohan
                EDUCATION
                B.Tech in Computer Science, 2025 (8.9 CGPA)
                SKILLS
                Java, Spring Boot, MySQL, React.js, Git, Docker
                PROJECTS
                Mock Interview Platform
                • Developed REST APIs in Java and Spring Boot serving 500+ practice questions.
                • Implemented JWT authentication and MySQL persistence.
                • Built interactive React frontend reducing page load latency by 30%.
                """;
        ParsedResumeDto parsed = parserService.parseRawText(resume, "rohan.pdf");
        var issues = formattingService.analyzeFormatting(parsed, CandidateLevel.FRESHER);
        var skills = extractionService.extractSkills(parsed);
        var skillAnalysis = matchingService.matchSkills(parsed, skills, new GeminiAnalysisDto.JobRequirements(), List.of());

        var result = scoringService.scoreGeneral(parsed, issues, skillAnalysis, null);
        assertTrue(result.totalScore() >= 70.0, "Fresher with strong projects should score well: " + result.totalScore());
        assertTrue(result.totalScore() <= 100.0);
    }

    @Test
    void matchesSixOutOfEightRequiredSkillsAndNormalizesWithoutPreferred() {
        String resume = """
                Dev Candidate
                dev@example.com | 9876543210
                SKILLS
                Java, Spring Boot, MySQL, REST API, Git, Docker
                PROJECTS
                • Developed microservices using Java, Spring Boot, and MySQL.
                """;
        String jd = """
                Looking for a Backend Developer with required skills:
                Java, Spring Boot, MySQL, REST API, Git, Docker, Kubernetes, Redis.
                """;

        ParsedResumeDto parsed = parserService.parseRawText(resume, "dev.pdf");
        var issues = formattingService.analyzeFormatting(parsed, CandidateLevel.FRESHER);
        var extracted = extractionService.extractSkills(parsed);
        var reqs = jdService.extractRequirements(jd, null);
        var skillAnalysis = matchingService.matchSkills(parsed, extracted, reqs, List.of());

        assertEquals(6, skillAnalysis.getMatchedRequiredSkills().size());
        assertEquals(2, skillAnalysis.getMissingRequiredSkills().size());
        assertEquals(75.0, skillAnalysis.getRequiredSkillMatchPercentage());

        var score = scoringService.scoreJobSpecific(parsed, CandidateLevel.FRESHER, issues, skillAnalysis, reqs, null);
        assertTrue(score.incompleteCategories(), "Preferred skills & education should be marked not applicable when absent from JD");
        assertTrue(score.totalScore() > 0 && score.totalScore() <= 100.0);
    }

    @Test
    void javaResumeAgainstJavaScriptJdDoesNotFalseMatchJava() {
        String resume = """
                Java Dev
                java@example.com | 9876543210
                SKILLS
                Java, Spring Boot, MySQL
                PROJECTS
                • Built backend service in Java.
                """;
        String jd = "Required skills: JavaScript, React, Node.js";

        ParsedResumeDto parsed = parserService.parseRawText(resume, "java.pdf");
        var extracted = extractionService.extractSkills(parsed);
        var reqs = jdService.extractRequirements(jd, null);
        var skillAnalysis = matchingService.matchSkills(parsed, extracted, reqs, List.of());

        assertEquals(0, skillAnalysis.getMatchedRequiredSkills().size());
        assertEquals(3, skillAnalysis.getMissingRequiredSkills().size());
    }

    @Test
    void penalizesMissingContactInfoDeterministically() {
        String resume = """
                SKILLS
                Python, Django, PostgreSQL
                PROJECTS
                • Built a web scraper and API service using Django and PostgreSQL.
                """;
        ParsedResumeDto parsed = parserService.parseRawText(resume, "nocontact.pdf");
        var issues = formattingService.analyzeFormatting(parsed, CandidateLevel.FRESHER);
        assertTrue(issues.stream().anyMatch(i -> "MISSING_CONTACT_INFO".equals(i.getIssueId())));
    }

    @Test
    void benchmarkRanksEvidenceAgainstTheSameJavaBackendRole() {
        String role = "Required: Java, Spring Boot and SQL. Preferred: Docker.";
        String template = """
                Morgan Example
                morgan@example.test | +1 202 555 0147
                EDUCATION
                Bachelor of Science
                SKILLS
                %s
                PROJECTS
                %s
                """;
        double full = benchmarkScore(template.formatted("Java, Spring Boot, SQL, Docker",
                "Built a ticketing service in Java and Spring Boot, wrote SQL queries and shipped it using Docker."), role);
        double partial = benchmarkScore(template.formatted("Java, SQL",
                "Built a ticketing service in Java and wrote SQL queries for its repository."), role);
        double unrelated = benchmarkScore(template.formatted("JavaScript, React, HTML",
                "Built a ticketing interface using JavaScript and React and added keyboard navigation."), role);
        assertTrue(full > partial && partial > unrelated,
                () -> "Expected full > partial > unrelated, got " + full + ", " + partial + ", " + unrelated);
    }

    private double benchmarkScore(String text, String role) {
        var candidate = parserService.parseRawText(text, "benchmark.txt");
        var requirements = jdService.extractRequirements(role, null);
        var matches = matchingService.matchSkills(candidate, extractionService.extractSkills(candidate), requirements, List.of());
        return scoringService.scoreJobSpecific(candidate, CandidateLevel.FRESHER,
                formattingService.analyzeFormatting(candidate, CandidateLevel.FRESHER), matches, requirements, null).totalScore();
    }
}
