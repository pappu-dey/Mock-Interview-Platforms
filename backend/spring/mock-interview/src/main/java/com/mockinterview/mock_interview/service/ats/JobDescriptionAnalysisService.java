package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.GeminiAnalysisDto;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class JobDescriptionAnalysisService {

    private static final Pattern PREFERRED_SPLIT = Pattern.compile(
            "(?im)^\\s*(?:preferred|nice\\s+to\\s+have|good\\s+to\\s+have|bonus|optional|plus).*$"
    );
    private static final Pattern EXPERIENCE_REQ_PATTERN = Pattern.compile("(\\d+\\s*[-–+]?\\s*\\d*\\s*\\+?\\s*years?\\s+(?:of\\s+)?experience[^.\\n]*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern EDUCATION_REQ_PATTERN = Pattern.compile("((?:b\\.?tech|b\\.?e\\.?|m\\.?tech|bachelor|master|bsc|msc|mca|degree)[^.\\n]*)", Pattern.CASE_INSENSITIVE);

    private final SkillNormalizationService normalizationService;

    public JobDescriptionAnalysisService(SkillNormalizationService normalizationService) {
        this.normalizationService = normalizationService;
    }

    public GeminiAnalysisDto.JobRequirements extractRequirements(String jobDescription, GeminiAnalysisDto.JobRequirements aiRequirements) {
        GeminiAnalysisDto.JobRequirements reqs = new GeminiAnalysisDto.JobRequirements();
        if (jobDescription == null || jobDescription.isBlank()) {
            return reqs;
        }

        String requiredText = jobDescription;
        String preferredText = "";
        Matcher splitMatcher = PREFERRED_SPLIT.matcher(jobDescription);
        if (splitMatcher.find()) {
            requiredText = jobDescription.substring(0, splitMatcher.start());
            preferredText = jobDescription.substring(splitMatcher.start());
        }
        final String reqSectionText = requiredText;
        final String prefSectionText = preferredText;

        Set<String> requiredSet = new LinkedHashSet<>();
        Set<String> preferredSet = new LinkedHashSet<>();

        for (SkillNormalizationService.SkillDefinition def : normalizationService.getAllDefinitions()) {
            boolean inReq = def.allForms().stream().anyMatch(f -> normalizationService.containsSkill(reqSectionText, f));
            boolean inPref = !prefSectionText.isBlank() && def.allForms().stream().anyMatch(f -> normalizationService.containsSkill(prefSectionText, f));
            if (inReq) {
                requiredSet.add(def.canonicalName());
            } else if (inPref) {
                preferredSet.add(def.canonicalName());
            }
        }

        if (aiRequirements != null) {
            if (aiRequirements.getRequiredSkills() != null) {
                for (String s : aiRequirements.getRequiredSkills()) {
                    String norm = normalizationService.normalizeSkill(s);
                    if (isStated(jobDescription, s) && !norm.isBlank() && !preferredSet.contains(norm)) {
                        requiredSet.add(norm);
                    }
                }
            }
            if (aiRequirements.getPreferredSkills() != null) {
                for (String s : aiRequirements.getPreferredSkills()) {
                    String norm = normalizationService.normalizeSkill(s);
                    if (isStated(jobDescription, s) && !norm.isBlank() && !requiredSet.contains(norm)) {
                        preferredSet.add(norm);
                    }
                }
            }
            if (aiRequirements.getEducationRequirements() != null) {
                aiRequirements.getEducationRequirements().stream()
                        .filter(value -> isStated(jobDescription, value)).distinct().forEach(reqs.getEducationRequirements()::add);
            }
            if (aiRequirements.getExperienceRequirements() != null) {
                aiRequirements.getExperienceRequirements().stream()
                        .filter(value -> isStated(jobDescription, value)).distinct().forEach(reqs.getExperienceRequirements()::add);
            }
            if (aiRequirements.getOtherEligibilityRequirements() != null) {
                aiRequirements.getOtherEligibilityRequirements().stream()
                        .filter(value -> isStated(jobDescription, value)).distinct()
                        .forEach(reqs.getOtherEligibilityRequirements()::add);
            }
            if (aiRequirements.getResponsibilities() != null) {
                aiRequirements.getResponsibilities().stream()
                        .filter(value -> isStated(jobDescription, value)).distinct().forEach(reqs.getResponsibilities()::add);
            }
        }

        if (reqs.getEducationRequirements().isEmpty()) {
            Matcher eduMatcher = EDUCATION_REQ_PATTERN.matcher(requiredText);
            while (eduMatcher.find() && reqs.getEducationRequirements().size() < 3) {
                reqs.getEducationRequirements().add(eduMatcher.group(1).trim());
            }
        }

        if (reqs.getExperienceRequirements().isEmpty()) {
            Matcher expMatcher = EXPERIENCE_REQ_PATTERN.matcher(requiredText);
            while (expMatcher.find() && reqs.getExperienceRequirements().size() < 3) {
                reqs.getExperienceRequirements().add(expMatcher.group(1).trim());
            }
        }

        reqs.setRequiredSkills(new ArrayList<>(requiredSet));
        reqs.setPreferredSkills(new ArrayList<>(preferredSet));
        return reqs;
    }
    private boolean isStated(String jobDescription, String requirement) {
        return requirement != null && !requirement.isBlank()
                && normalizationService.containsSkill(jobDescription.replaceAll("\\s+", " "),
                        requirement.strip().replaceAll("\\s+", " "));
    }
}
