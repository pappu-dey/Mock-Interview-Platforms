package com.mockinterview.mock_interview.service.ats;

import com.mockinterview.mock_interview.dto.ats.ParsedResumeDto;
import com.mockinterview.mock_interview.dto.ats.SkillAnalysisDto;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class SkillExtractionService {

    private static final Set<String> EVIDENCE_SECTIONS = Set.of("PROJECTS", "EXPERIENCE", "INTERNSHIPS");

    private final SkillNormalizationService normalizationService;

    public SkillExtractionService(SkillNormalizationService normalizationService) {
        this.normalizationService = normalizationService;
    }

    public List<SkillAnalysisDto.SkillEvidence> extractSkills(ParsedResumeDto parsed) {
        if (parsed == null || parsed.getRawText() == null || parsed.getRawText().isBlank()) {
            return List.of();
        }

        Map<String, String> sections = parsed.getSections() != null ? parsed.getSections() : Map.of();
        Map<String, SkillAnalysisDto.SkillEvidence> uniqueByCanonical = new LinkedHashMap<>();

        for (SkillNormalizationService.SkillDefinition def : normalizationService.getAllDefinitions()) {
            String foundSection = null;
            String foundTerm = null;
            String snippet = null;
            boolean supportedInWorkOrProjects = false;

            for (Map.Entry<String, String> sec : sections.entrySet()) {
                for (String form : def.allForms()) {
                    String match = normalizationService.findMatchedSnippet(sec.getValue(), form);
                    if (match != null) {
                        if (foundSection == null) {
                            foundSection = sec.getKey();
                            foundTerm = form;
                            snippet = match;
                        }
                        if (EVIDENCE_SECTIONS.contains(sec.getKey())) {
                            supportedInWorkOrProjects = true;
                            foundSection = sec.getKey();
                            foundTerm = form;
                            snippet = match;
                            break;
                        }
                    }
                }
                if (supportedInWorkOrProjects) break;
            }

            if (foundSection == null) {
                for (String form : def.allForms()) {
                    String match = normalizationService.findMatchedSnippet(parsed.getRawText(), form);
                    if (match != null) {
                        foundSection = "GENERAL";
                        foundTerm = form;
                        snippet = match;
                        break;
                    }
                }
            }

            if (foundSection != null) {
                uniqueByCanonical.put(def.canonicalName().toLowerCase(Locale.ROOT),
                        SkillAnalysisDto.SkillEvidence.builder()
                                .canonicalName(def.canonicalName())
                                .category(def.category())
                                .matchedTerm(foundTerm)
                                .section(foundSection)
                                .evidence(snippet)
                                .supportedByProjectOrExperience(supportedInWorkOrProjects)
                                .build());
            }
        }

        return new ArrayList<>(uniqueByCanonical.values());
    }

    public Map<String, List<String>> groupByCategory(List<SkillAnalysisDto.SkillEvidence> skills) {
        Map<String, List<String>> grouped = new LinkedHashMap<>();
        if (skills == null) return grouped;
        for (SkillAnalysisDto.SkillEvidence skill : skills) {
            grouped.computeIfAbsent(skill.getCategory(), k -> new ArrayList<>())
                    .add(skill.getCanonicalName());
        }
        return grouped;
    }
}
