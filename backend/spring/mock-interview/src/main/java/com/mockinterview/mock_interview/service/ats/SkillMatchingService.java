package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.GeminiAnalysisDto;
import com.mockinterview.mock_interview.dto.ats.ParsedResumeDto;
import com.mockinterview.mock_interview.dto.ats.RequirementStatus;
import com.mockinterview.mock_interview.dto.ats.SkillAnalysisDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class SkillMatchingService {

    private final SkillNormalizationService normalizationService;
    private final SkillExtractionService extractionService;

    @Value("${resume.analysis.partial-match-weight:0.5}")
    private double partialMatchWeight = 0.5;

    public SkillMatchingService(SkillNormalizationService normalizationService,
                                SkillExtractionService extractionService) {
        this.normalizationService = normalizationService;
        this.extractionService = extractionService;
    }

    public SkillAnalysisDto matchSkills(
            ParsedResumeDto parsed,
            List<SkillAnalysisDto.SkillEvidence> extractedSkills,
            GeminiAnalysisDto.JobRequirements jobRequirements,
            List<GeminiAnalysisDto.SkillMatch> aiMatches) {

        Map<String, SkillAnalysisDto.SkillEvidence> resumeSkillMap = new LinkedHashMap<>();
        for (SkillAnalysisDto.SkillEvidence se : extractedSkills) {
            resumeSkillMap.put(se.getCanonicalName().toLowerCase(Locale.ROOT), se);
        }

        List<SkillAnalysisDto.MatchedSkillItem> matchedRequired = new ArrayList<>();
        List<SkillAnalysisDto.MatchedSkillItem> matchedPreferred = new ArrayList<>();
        List<SkillAnalysisDto.MatchedSkillItem> partiallyMatched = new ArrayList<>();
        List<SkillAnalysisDto.MissingSkillItem> missingRequired = new ArrayList<>();
        List<SkillAnalysisDto.MissingSkillItem> missingPreferred = new ArrayList<>();

        if (jobRequirements != null) {
            evaluateList(jobRequirements.getRequiredSkills(), "REQUIRED", parsed, extractedSkills, resumeSkillMap,
                    aiMatches, matchedRequired, partiallyMatched, missingRequired);
            evaluateList(jobRequirements.getPreferredSkills(), "PREFERRED", parsed, extractedSkills, resumeSkillMap,
                    aiMatches, matchedPreferred, partiallyMatched, missingPreferred);
        }

        double reqPct = computeMatchPercent(matchedRequired.size(),
                countPartialForImportance(partiallyMatched, "REQUIRED"),
                matchedRequired.size() + countPartialForImportance(partiallyMatched, "REQUIRED") + missingRequired.size());

        double prefPct = computeMatchPercent(matchedPreferred.size(),
                countPartialForImportance(partiallyMatched, "PREFERRED"),
                matchedPreferred.size() + countPartialForImportance(partiallyMatched, "PREFERRED") + missingPreferred.size());

        int totalAll = matchedRequired.size() + matchedPreferred.size() + partiallyMatched.size()
                + missingRequired.size() + missingPreferred.size();
        double overallPct = computeMatchPercent(matchedRequired.size() + matchedPreferred.size(),
                partiallyMatched.size(), totalAll);

        return SkillAnalysisDto.builder()
                .extractedSkills(extractedSkills)
                .categorizedSkills(extractionService.groupByCategory(extractedSkills))
                .matchedRequiredSkills(matchedRequired)
                .matchedPreferredSkills(matchedPreferred)
                .partiallyMatchedSkills(partiallyMatched)
                .missingRequiredSkills(missingRequired)
                .missingPreferredSkills(missingPreferred)
                .requiredSkillMatchPercentage(round1(reqPct))
                .preferredSkillMatchPercentage(round1(prefPct))
                .overallSkillMatchPercentage(round1(overallPct))
                .build();
    }

    private void evaluateList(
            List<String> skills,
            String importance,
            ParsedResumeDto parsed,
            List<SkillAnalysisDto.SkillEvidence> extractedSkills,
            Map<String, SkillAnalysisDto.SkillEvidence> resumeSkillMap,
            List<GeminiAnalysisDto.SkillMatch> aiMatches,
            List<SkillAnalysisDto.MatchedSkillItem> matchedOut,
            List<SkillAnalysisDto.MatchedSkillItem> partialOut,
            List<SkillAnalysisDto.MissingSkillItem> missingOut) {

        if (skills == null) return;
        Set<String> seenCanonical = new HashSet<>();

        for (String rawReq : skills) {
            String canonicalReq = normalizationService.normalizeSkill(rawReq);
            if (canonicalReq.isBlank() || !seenCanonical.add(canonicalReq.toLowerCase(Locale.ROOT))) {
                continue;
            }

            SkillAnalysisDto.SkillEvidence exact = resumeSkillMap.get(canonicalReq.toLowerCase(Locale.ROOT));
            if (exact != null) {
                boolean isAlias = !exact.getMatchedTerm().equalsIgnoreCase(rawReq.trim());
                matchedOut.add(SkillAnalysisDto.MatchedSkillItem.builder()
                        .requiredSkill(canonicalReq)
                        .resumeSkill(exact.getCanonicalName())
                        .importance(importance)
                        .status(RequirementStatus.MATCHED)
                        .matchType(isAlias ? "ALIAS" : "EXACT")
                        .section(exact.getSection())
                        .evidence(exact.getEvidence())
                        .reason(isAlias
                                ? "Matched via normalized alias '" + exact.getMatchedTerm() + "' in " + exact.getSection()
                                : "Explicitly found in " + exact.getSection())
                        .build());
                continue;
            }

            // Check raw text directly if skill wasn't in dictionary
            String directSnippet = normalizationService.findMatchedSnippet(parsed.getRawText(), canonicalReq);
            if (directSnippet != null) {
                matchedOut.add(SkillAnalysisDto.MatchedSkillItem.builder()
                        .requiredSkill(canonicalReq)
                        .resumeSkill(canonicalReq)
                        .importance(importance)
                        .status(RequirementStatus.MATCHED)
                        .matchType("EXACT")
                        .section("GENERAL")
                        .evidence(directSnippet)
                        .reason("Explicitly found in resume text.")
                        .build());
                continue;
            }

            // Check validated dictionary partial relationships
            SkillAnalysisDto.MatchedSkillItem partialFromDict = findDictionaryPartial(canonicalReq, importance, extractedSkills);
            if (partialFromDict != null) {
                partialOut.add(partialFromDict);
                continue;
            }

            // Check validated AI semantic match (only if evidence is actually grounded in resume text)
            SkillAnalysisDto.MatchedSkillItem aiSemantic = findValidatedAiMatch(canonicalReq, importance, parsed, aiMatches);
            if (aiSemantic != null) {
                if (aiSemantic.getStatus() == RequirementStatus.MATCHED) {
                    matchedOut.add(aiSemantic);
                } else {
                    partialOut.add(aiSemantic);
                }
                continue;
            }

            missingOut.add(SkillAnalysisDto.MissingSkillItem.builder()
                    .skill(canonicalReq)
                    .importance(importance)
                    .status(RequirementStatus.NOT_FOUND)
                    .reason("Not found in extracted resume text.")
                    .recommendation("If you have experience with " + canonicalReq + ", add it to Skills or a relevant project; otherwise consider learning it.")
                    .build());
        }
    }

    private SkillAnalysisDto.MatchedSkillItem findDictionaryPartial(
            String canonicalReq,
            String importance,
            List<SkillAnalysisDto.SkillEvidence> extractedSkills) {

        for (SkillAnalysisDto.SkillEvidence se : extractedSkills) {
            Optional<SkillNormalizationService.PartialMatchInfo> rel =
                    normalizationService.findPartialRelationship(canonicalReq, se.getCanonicalName());
            if (rel.isPresent()) {
                return SkillAnalysisDto.MatchedSkillItem.builder()
                        .requiredSkill(canonicalReq)
                        .resumeSkill(se.getCanonicalName())
                        .importance(importance)
                        .status(RequirementStatus.PARTIALLY_MATCHED)
                        .matchType("PARTIAL")
                        .section(se.getSection())
                        .evidence(se.getEvidence())
                        .reason(rel.get().reason())
                        .build();
            }
        }
        return null;
    }

    private SkillAnalysisDto.MatchedSkillItem findValidatedAiMatch(
            String canonicalReq,
            String importance,
            ParsedResumeDto parsed,
            List<GeminiAnalysisDto.SkillMatch> aiMatches) {

        if (aiMatches == null || parsed.getRawText() == null) return null;
        String lowerRaw = parsed.getRawText().toLowerCase(Locale.ROOT);

        for (GeminiAnalysisDto.SkillMatch m : aiMatches) {
            if (m.getRequiredSkill() == null) continue;
            String normAiReq = normalizationService.normalizeSkill(m.getRequiredSkill());
            if (!normAiReq.equalsIgnoreCase(canonicalReq)) continue;

            // Validate evidence is grounded in resume
            String evidence = m.getEvidence() != null ? m.getEvidence().trim() : "";
            String resumeSkill = m.getResumeSkill() != null ? m.getResumeSkill().trim() : "";
            String normalizedResumeSkill = normalizationService.normalizeSkill(resumeSkill);
            boolean evidenceGrounded = !evidence.isBlank() && lowerRaw.contains(evidence.toLowerCase(Locale.ROOT))
                    && !resumeSkill.isBlank() && normalizationService.containsSkill(evidence, resumeSkill);
            boolean semantic = "PARTIAL".equalsIgnoreCase(m.getMatchType()) || "SEMANTIC".equalsIgnoreCase(m.getMatchType());
            if (!evidenceGrounded || !semantic || m.getReason() == null || m.getReason().isBlank()
                    || normalizationService.findPartialRelationship(canonicalReq, normalizedResumeSkill).isEmpty()) {
                continue;
            }
            String section = parsed.getSections().entrySet().stream()
                    .filter(entry -> entry.getValue().toLowerCase(Locale.ROOT).contains(evidence.toLowerCase(Locale.ROOT)))
                    .map(Map.Entry::getKey).findFirst().orElse("GENERAL");
            return SkillAnalysisDto.MatchedSkillItem.builder()
                    .requiredSkill(canonicalReq)
                    .resumeSkill(normalizedResumeSkill)
                    .importance(importance)
                    .status(RequirementStatus.PARTIALLY_MATCHED)
                    .matchType("PARTIAL")
                    .section(section)
                    .evidence(evidence)
                    .reason(m.getReason() != null ? m.getReason() : "Validated semantic match from resume evidence.")
                    .build();
        }
        return null;
    }

    private int countPartialForImportance(List<SkillAnalysisDto.MatchedSkillItem> list, String importance) {
        return (int) list.stream().filter(i -> importance.equalsIgnoreCase(i.getImportance())).count();
    }

    private double computeMatchPercent(int exactCount, int partialCount, int total) {
        if (total <= 0) return 0.0;
        double score = ((exactCount + partialMatchWeight * partialCount) / total) * 100.0;
        return Math.max(0.0, Math.min(100.0, score));
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
