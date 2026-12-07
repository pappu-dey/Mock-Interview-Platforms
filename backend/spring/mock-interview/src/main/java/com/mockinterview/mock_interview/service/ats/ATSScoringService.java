package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ATSScoringService {

    private static final Pattern ACTION_VERB_PATTERN = Pattern.compile(
            "\\b(developed|built|designed|implemented|created|engineered|architected|optimized|reduced|improved|increased|led|managed|automated|deployed|integrated|tested|analyzed|resolved|collaborated)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern METRIC_PATTERN = Pattern.compile("\\b\\d+(?:\\.\\d+)?%?|\\$\\d+|\\d+\\+|\\d+x\\b");

    @Value("${resume.analysis.scoring-version:1.0}")
    private String scoringVersion = "1.0";

    @Value("${resume.analysis.partial-match-weight:0.5}")
    private double partialMatchWeight = 0.5;

    @Value("${resume.analysis.weights.general-parseability:25}")
    private double generalParseabilityWeight = 25;

    @Value("${resume.analysis.weights.sections:20}")
    private double sectionsWeight = 20;

    @Value("${resume.analysis.weights.general-content:20}")
    private double generalContentWeight = 20;

    @Value("${resume.analysis.weights.skills:15}")
    private double skillsWeight = 15;

    @Value("${resume.analysis.weights.grammar:10}")
    private double grammarWeight = 10;

    @Value("${resume.analysis.weights.contact:10}")
    private double contactWeight = 10;

    @Value("${resume.analysis.weights.required-skills:35}")
    private double requiredSkillsWeight = 35;

    @Value("${resume.analysis.weights.preferred-skills:10}")
    private double preferredSkillsWeight = 10;

    @Value("${resume.analysis.weights.relevance:20}")
    private double relevanceWeight = 20;

    @Value("${resume.analysis.weights.education:10}")
    private double educationWeight = 10;

    @Value("${resume.analysis.weights.job-parseability:15}")
    private double jobParseabilityWeight = 15;

    @Value("${resume.analysis.weights.job-content:10}")
    private double jobContentWeight = 10;

    String scoringConfiguration() {
        return List.of(partialMatchWeight, generalParseabilityWeight, sectionsWeight, generalContentWeight, skillsWeight, grammarWeight, contactWeight, requiredSkillsWeight, preferredSkillsWeight, relevanceWeight, educationWeight, jobParseabilityWeight, jobContentWeight).toString();
    }

    public record ScoringResult(
            double totalScore,
            String classification,
            List<ScoreCategoryDto> breakdown,
            boolean incompleteCategories
    ) {}

    public ScoringResult scoreGeneral(
            ParsedResumeDto parsed,
            List<FormattingIssueDto> formattingIssues,
            SkillAnalysisDto skillAnalysis,
            GeminiAnalysisDto ai) {

        return scoreGeneral(parsed, CandidateLevel.FRESHER, formattingIssues, skillAnalysis, ai);
    }

    public ScoringResult scoreGeneral(
            ParsedResumeDto parsed, CandidateLevel level, List<FormattingIssueDto> formattingIssues,
            SkillAnalysisDto skillAnalysis, GeminiAnalysisDto ai) {
        List<ScoreCategoryDto> categories = new ArrayList<>();
        boolean incomplete = false;

        ScoreCategoryDto parseability = scoreParseability(parsed, formattingIssues, generalParseabilityWeight);
        ScoreCategoryDto sections = scoreSectionCompleteness(parsed, level, sectionsWeight);
        ScoreCategoryDto content = scoreContentQuality(parsed, ai, generalContentWeight);
        ScoreCategoryDto skills = scoreSkillsPresentation(parsed, skillAnalysis, skillsWeight);
        ScoreCategoryDto grammar = scoreGrammarReadability(parsed, ai, grammarWeight);
        ScoreCategoryDto contact = scoreContactInfo(parsed, contactWeight);

        categories.addAll(List.of(parseability, sections, content, skills, grammar, contact));
        for (ScoreCategoryDto c : categories) {
            if (!c.isEvaluated()) incomplete = true;
        }

        double total = normalizeTo100(categories);
        return new ScoringResult(total, classify(total), categories, incomplete);
    }

    public ScoringResult scoreJobSpecific(
            ParsedResumeDto parsed,
            CandidateLevel level,
            List<FormattingIssueDto> formattingIssues,
            SkillAnalysisDto skillAnalysis,
            GeminiAnalysisDto.JobRequirements jobRequirements,
            GeminiAnalysisDto ai) {

        List<ScoreCategoryDto> categories = new ArrayList<>();
        boolean incomplete = false;

        // 1. Required skills (35)
        int reqMatched = skillAnalysis.getMatchedRequiredSkills().size();
        int reqPartial = (int) skillAnalysis.getPartiallyMatchedSkills().stream()
                .filter(i -> "REQUIRED".equalsIgnoreCase(i.getImportance())).count();
        int reqMissing = skillAnalysis.getMissingRequiredSkills().size();
        int reqTotal = reqMatched + reqPartial + reqMissing;

        ScoreCategoryDto reqCat;
        if (reqTotal == 0) {
            reqCat = ScoreCategoryDto.builder()
                    .category("Required Skills Matching")
                    .earnedScore(0)
                    .maxScore(requiredSkillsWeight)
                    .evaluated(false)
                    .explanation("No explicit required technical skills were extracted from the job description; weight normalized across applicable categories.")
                    .build();
        } else {
            double earned = clamp(((reqMatched + partialMatchWeight * reqPartial) / reqTotal) * requiredSkillsWeight, 0, requiredSkillsWeight);
            reqCat = ScoreCategoryDto.builder()
                    .category("Required Skills Matching")
                    .earnedScore(round1(earned))
                    .maxScore(requiredSkillsWeight)
                    .evaluated(true)
                    .explanation(String.format("Matched %d required skill(s) and %d partial match(es) out of %d unique required skills.", reqMatched, reqPartial, reqTotal))
                    .evidence(skillAnalysis.getMatchedRequiredSkills().stream().map(SkillAnalysisDto.MatchedSkillItem::getRequiredSkill).limit(8).toList())
                    .issues(skillAnalysis.getMissingRequiredSkills().stream().map(m -> "Not found: " + m.getSkill()).limit(6).toList())
                    .build();
        }
        categories.add(reqCat);

        // 2. Preferred skills (10)
        int prefMatched = skillAnalysis.getMatchedPreferredSkills().size();
        int prefPartial = (int) skillAnalysis.getPartiallyMatchedSkills().stream()
                .filter(i -> "PREFERRED".equalsIgnoreCase(i.getImportance())).count();
        int prefMissing = skillAnalysis.getMissingPreferredSkills().size();
        int prefTotal = prefMatched + prefPartial + prefMissing;

        ScoreCategoryDto prefCat;
        if (prefTotal == 0) {
            prefCat = ScoreCategoryDto.builder()
                    .category("Preferred Skills Matching")
                    .earnedScore(0)
                    .maxScore(preferredSkillsWeight)
                    .evaluated(false)
                    .explanation("Job description lists no separate preferred skills; weight normalized across applicable categories.")
                    .build();
        } else {
            double earned = clamp(((prefMatched + partialMatchWeight * prefPartial) / prefTotal) * preferredSkillsWeight, 0, preferredSkillsWeight);
            prefCat = ScoreCategoryDto.builder()
                    .category("Preferred Skills Matching")
                    .earnedScore(round1(earned))
                    .maxScore(preferredSkillsWeight)
                    .evaluated(true)
                    .explanation(String.format("Matched %d preferred skill(s) and %d partial match(es) out of %d preferred skills.", prefMatched, prefPartial, prefTotal))
                    .build();
        }
        categories.add(prefCat);

        // 3. Project and experience relevance (20)
        categories.add(scoreProjectAndExperienceRelevance(parsed, level, ai, relevanceWeight));

        // 4. Education and qualification matching (10)
        categories.add(scoreEducationMatching(jobRequirements, ai, educationWeight));

        // 5. ATS parseability (15)
        categories.add(scoreParseability(parsed, formattingIssues, jobParseabilityWeight));

        // 6. Content quality (10)
        categories.add(scoreContentQuality(parsed, ai, jobContentWeight));

        for (ScoreCategoryDto c : categories) {
            if (!c.isEvaluated()) incomplete = true;
        }

        double total = normalizeTo100(categories);
        return new ScoringResult(total, classify(total), categories, incomplete);
    }

    private ScoreCategoryDto scoreParseability(ParsedResumeDto parsed, List<FormattingIssueDto> issues, double maxScore) {
        double ratio = 1.0;
        List<String> issueTitles = new ArrayList<>();
        for (FormattingIssueDto issue : issues) {
            if (issue.getSeverity() == IssueSeverity.CRITICAL) {
                ratio -= 0.25;
                issueTitles.add(issue.getTitle());
            } else if (issue.getSeverity() == IssueSeverity.WARNING) {
                ratio -= issue.isCompatibilityRisk() ? 0.08 : 0.12;
                issueTitles.add(issue.getTitle());
            } else {
                ratio -= 0.03;
            }
        }
        if (parsed.getWordCount() < 120) ratio -= 0.12;
        double earned = clamp(ratio * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("ATS Parseability")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation(issueTitles.isEmpty()
                        ? "Clean text extraction, standard structure, and strong ATS compatibility."
                        : "Evaluated text extraction quality, reading order, and layout compatibility.")
                .evidence(List.of("Extracted " + parsed.getWordCount() + " words across " + parsed.getPageCount() + " page(s)"))
                .issues(issueTitles)
                .build();
    }

    private ScoreCategoryDto scoreSectionCompleteness(ParsedResumeDto parsed, CandidateLevel level, double maxScore) {
        List<String> detected = parsed.getDetectedSectionNames() != null ? parsed.getDetectedSectionNames() : List.of();
        Set<String> set = new HashSet<>(detected);
        double score = 0;
        List<String> missing = new ArrayList<>();

        if (set.contains("EDUCATION")) score += 5; else missing.add("Education");
        if (set.contains("SKILLS")) score += 5; else missing.add("Skills");

        if (level == CandidateLevel.EXPERIENCED) {
            if (set.contains("EXPERIENCE")) score += 8; else missing.add("Work Experience");
            if (set.contains("SUMMARY")) score += 2; else missing.add("Professional Summary");
        } else if (set.contains("PROJECTS") || set.contains("INTERNSHIPS") || set.contains("EXPERIENCE")) {
            score += 10;
        } else {
            missing.add("Projects, Internships, or Experience");
        }

        double earned = clamp((score / 20.0) * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("Section Completeness")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation(missing.isEmpty()
                        ? "All essential resume sections are clearly present."
                        : "Evaluated core sections (Education, Skills, Projects/Experience) fairly for your level.")
                .evidence(detected.isEmpty() ? List.of() : List.of("Detected sections: " + String.join(", ", detected)))
                .issues(missing.stream().map(m -> "Missing clear section: " + m).toList())
                .build();
    }

    private ScoreCategoryDto scoreContentQuality(ParsedResumeDto parsed, GeminiAnalysisDto ai, double maxScore) {
        String text = parsed.getRawText() != null ? parsed.getRawText() : "";
        int actionVerbs = countMatches(ACTION_VERB_PATTERN, text);
        int metrics = countMatches(METRIC_PATTERN, text);
        int bullets = text.split("(?m)^\\s*[•\\-*]").length - 1;

        double ruleRatio = 0.35;
        if (bullets >= 4) ruleRatio += 0.20;
        else if (bullets >= 2) ruleRatio += 0.10;
        if (actionVerbs >= 6) ruleRatio += 0.25;
        else if (actionVerbs >= 3) ruleRatio += 0.15;
        if (metrics >= 2) ruleRatio += 0.20;
        else if (metrics >= 1) ruleRatio += 0.10;

        double finalRatio = ruleRatio;
        if (ai != null && ai.getContentEvaluation() != null) {
            double aiRatio = mapContentRating(ai.getContentEvaluation());
            finalRatio = (ruleRatio * 0.55) + (aiRatio * 0.45);
        }

        double earned = clamp(finalRatio * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("Content Quality")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation("Evaluated bullet clarity, action verbs, project/role specificity, and measurable outcomes.")
                .evidence(List.of("Action verbs found: " + actionVerbs, "Quantified details: " + metrics))
                .build();
    }

    private ScoreCategoryDto scoreSkillsPresentation(ParsedResumeDto parsed, SkillAnalysisDto skillAnalysis, double maxScore) {
        int totalSkills = skillAnalysis.getExtractedSkills().size();
        long supported = skillAnalysis.getExtractedSkills().stream()
                .filter(SkillAnalysisDto.SkillEvidence::isSupportedByProjectOrExperience)
                .count();
        boolean hasSkillsSection = parsed.getSections() != null && parsed.getSections().containsKey("SKILLS");

        double ratio = 0.2;
        if (hasSkillsSection) ratio += 0.25;
        if (totalSkills >= 6) ratio += 0.30;
        else if (totalSkills >= 3) ratio += 0.20;
        if (supported >= 3) ratio += 0.25;
        else if (supported >= 1) ratio += 0.15;

        double earned = clamp(ratio * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("Skills Presentation")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation(String.format("Detected %d normalized skills (%d supported by projects or experience).", totalSkills, supported))
                .evidence(skillAnalysis.getExtractedSkills().stream().map(SkillAnalysisDto.SkillEvidence::getCanonicalName).limit(8).toList())
                .build();
    }

    private ScoreCategoryDto scoreGrammarReadability(ParsedResumeDto parsed, GeminiAnalysisDto ai, double maxScore) {
        double ratio = 0.85;
        List<String> issues = new ArrayList<>();
        if (parsed.isBrokenTextExtraction()) ratio -= 0.25;
        if (parsed.isExcessiveWhitespace()) ratio -= 0.10;
        if (ai != null && ai.getGrammarIssues() != null) {
            int count = ai.getGrammarIssues().size();
            ratio -= Math.min(0.45, count * 0.08);
            ai.getGrammarIssues().stream().limit(3).forEach(g -> issues.add(g.getExplanation()));
        }
        double earned = clamp(ratio * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("Grammar and Readability")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation(issues.isEmpty() ? "Clear, readable, and professional phrasing." : "Identified minor grammar or clarity improvements.")
                .issues(issues)
                .build();
    }

    private ScoreCategoryDto scoreContactInfo(ParsedResumeDto parsed, double maxScore) {
        double score = 0;
        List<String> evidence = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        if (parsed.getEmail() != null) {
            score += 4.5;
            evidence.add("Email present");
        } else {
            missing.add("Email address missing");
        }
        if (parsed.getPhone() != null) {
            score += 3.5;
            evidence.add("Phone present");
        } else {
            missing.add("Phone number missing");
        }
        if (parsed.getCandidateName() != null) {
            score += 1.0;
        }
        if (parsed.getLinkedinUrl() != null || parsed.getGithubUrl() != null || parsed.getPortfolioUrl() != null) {
            score += 1.0;
            evidence.add("Professional profile link included");
        }

        double earned = clamp((score / 10.0) * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("Contact Information")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation("Checked accessible email, phone, and optional professional links.")
                .evidence(evidence)
                .issues(missing)
                .build();
    }

    private ScoreCategoryDto scoreProjectAndExperienceRelevance(ParsedResumeDto parsed, CandidateLevel level, GeminiAnalysisDto ai, double maxScore) {
        boolean hasProjects = parsed.getSections() != null && parsed.getSections().containsKey("PROJECTS");
        boolean hasExp = parsed.getSections() != null && (parsed.getSections().containsKey("EXPERIENCE") || parsed.getSections().containsKey("INTERNSHIPS"));

        double ratio = (hasProjects || hasExp) ? 0.55 : 0.25;
        if (hasProjects && hasExp) ratio = 0.70;

        if (ai != null) {
            long highProj = ai.getProjectAnalysis().stream().filter(p -> "HIGH".equalsIgnoreCase(p.getRelevance())).count();
            long medProj = ai.getProjectAnalysis().stream().filter(p -> "MEDIUM".equalsIgnoreCase(p.getRelevance())).count();
            String expRel = ai.getExperienceAnalysis() != null ? ai.getExperienceAnalysis().getRelevance() : "UNKNOWN";

            if (highProj > 0) ratio = Math.max(ratio, 0.85);
            else if (medProj > 0) ratio = Math.max(ratio, 0.70);

            if ("HIGH".equalsIgnoreCase(expRel)) ratio = Math.min(1.0, ratio + 0.15);
            else if ("MEDIUM".equalsIgnoreCase(expRel)) ratio = Math.min(1.0, ratio + 0.08);
            else if ((level == CandidateLevel.STUDENT || level == CandidateLevel.FRESHER) && highProj > 0) {
                ratio = Math.max(ratio, 0.85);
            }
        }

        double earned = clamp(ratio * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("Project and Experience Relevance")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation("Evaluated alignment of projects, internships, and work experience with the target role.")
                .build();
    }

    private ScoreCategoryDto scoreEducationMatching(GeminiAnalysisDto.JobRequirements reqs, GeminiAnalysisDto ai, double maxScore) {
        boolean hasEduReq = reqs != null && reqs.getEducationRequirements() != null && !reqs.getEducationRequirements().isEmpty();

        if (!hasEduReq) {
            return ScoreCategoryDto.builder()
                    .category("Education & Qualification Matching")
                    .earnedScore(0)
                    .maxScore(maxScore)
                    .evaluated(false)
                    .explanation("No explicit education requirement specified in job description; weight normalized.")
                    .build();
        }

        String status = ai != null && ai.getEducationAnalysis() != null ? ai.getEducationAnalysis().getStatus() : "";
        if (!"MEETS_REQUIREMENT".equalsIgnoreCase(status) && !"DOES_NOT_MEET".equalsIgnoreCase(status)) {
            return ScoreCategoryDto.builder()
                    .category("Education & Qualification Matching")
                    .maxScore(maxScore)
                    .evaluated(false)
                    .explanation("The job states an education requirement. Available evidence is insufficient to score it.")
                    .build();
        }

        double ratio = "MEETS_REQUIREMENT".equalsIgnoreCase(status) ? 1.0 : 0.0;
        double earned = clamp(ratio * maxScore, 0, maxScore);
        return ScoreCategoryDto.builder()
                .category("Education & Qualification Matching")
                .earnedScore(round1(earned))
                .maxScore(maxScore)
                .evaluated(true)
                .explanation("Evaluated candidate education against stated job qualifications.")
                .build();
    }

    private double normalizeTo100(List<ScoreCategoryDto> categories) {
        double applicableMax = categories.stream()
                .filter(ScoreCategoryDto::isEvaluated)
                .mapToDouble(ScoreCategoryDto::getMaxScore)
                .sum();
        if (applicableMax <= 0) return 0.0;
        double earnedSum = categories.stream()
                .filter(ScoreCategoryDto::isEvaluated)
                .mapToDouble(ScoreCategoryDto::getEarnedScore)
                .sum();
        return round1(clamp((earnedSum / applicableMax) * 100.0, 0.0, 100.0));
    }

    public String classify(double score) {
        if (score >= 90.0) return "Excellent";
        if (score >= 80.0) return "Strong";
        if (score >= 65.0) return "Good";
        if (score >= 50.0) return "Needs improvement";
        return "Significant improvement needed";
    }

    private double mapContentRating(GeminiAnalysisDto.ContentEvaluation eval) {
        return (ratingToDouble(eval.getClarity())
                + ratingToDouble(eval.getSpecificity())
                + ratingToDouble(eval.getActionOrientation())
                + ratingToDouble(eval.getAchievementEvidence())) / 4.0;
    }

    private double ratingToDouble(String rating) {
        if (rating == null) return 0.65;
        return switch (rating.trim().toUpperCase(Locale.ROOT)) {
            case "EXCELLENT", "HIGH", "STRONG" -> 0.95;
            case "GOOD" -> 0.80;
            case "MODERATE", "MEDIUM", "AVERAGE" -> 0.62;
            case "WEAK", "LOW", "POOR" -> 0.35;
            default -> 0.65;
        };
    }

    private int countMatches(Pattern p, String text) {
        Matcher m = p.matcher(text);
        int c = 0;
        while (m.find()) c++;
        return c;
    }

    private double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
