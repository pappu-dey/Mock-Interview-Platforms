package com.mockinterview.mock_interview.service.ats;

import jakarta.annotation.PostConstruct;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SkillNormalizationService {

    public record SkillDefinition(String canonicalName, String category, List<String> allForms) {}
    public record PartialMatchInfo(String reason) {}

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, SkillDefinition> canonicalMap = new LinkedHashMap<>();
    private final Map<String, String> aliasToCanonical = new LinkedHashMap<>();
    private final Map<String, Pattern> formPatterns = new LinkedHashMap<>();
    private final Map<String, String> partialPairs = new HashMap<>();

    @PostConstruct
    public void init() {
        loadDictionary();
    }

    public void loadDictionary() {
        canonicalMap.clear();
        aliasToCanonical.clear();
        formPatterns.clear();
        partialPairs.clear();

        try (InputStream is = new ClassPathResource("skills-dictionary.json").getInputStream()) {
            JsonNode root = objectMapper.readTree(is);
            JsonNode categories = root.path("categories");
            categories.properties().forEach(entry -> {
                String category = entry.getKey();
                for (JsonNode item : entry.getValue()) {
                    String canonical = item.path("canonical").asText();
                    List<String> forms = new ArrayList<>();
                    forms.add(canonical);
                    for (JsonNode alias : item.path("aliases")) {
                        forms.add(alias.asText());
                    }
                    SkillDefinition def = new SkillDefinition(canonical, category, forms);
                    canonicalMap.put(canonical.toLowerCase(Locale.ROOT), def);
                    for (String form : forms) {
                        String key = form.toLowerCase(Locale.ROOT).trim();
                        aliasToCanonical.put(key, canonical);
                        formPatterns.put(key, compileBoundaryPattern(form));
                    }
                }
            });

            for (JsonNode rel : root.path("partialRelationships")) {
                String a = rel.path("a").asText();
                String b = rel.path("b").asText();
                String reason = rel.path("reason").asText();
                partialPairs.put(pairKey(a, b), reason);
                partialPairs.put(pairKey(b, a), reason);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load skills-dictionary.json", e);
        }
    }

    public String normalizeSkill(String rawSkill) {
        if (rawSkill == null || rawSkill.isBlank()) return "";
        String cleaned = rawSkill.trim().replaceAll("\\s+", " ");
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (aliasToCanonical.containsKey(lower)) {
            return aliasToCanonical.get(lower);
        }
        return cleaned;
    }

    public String getCategory(String canonicalOrRaw) {
        String norm = normalizeSkill(canonicalOrRaw).toLowerCase(Locale.ROOT);
        SkillDefinition def = canonicalMap.get(norm);
        return def != null ? def.category() : "Other Skills";
    }

    public Optional<PartialMatchInfo> findPartialRelationship(String skillA, String skillB) {
        String normA = normalizeSkill(skillA);
        String normB = normalizeSkill(skillB);
        if (normA.equalsIgnoreCase(normB)) {
            return Optional.empty();
        }
        String reason = partialPairs.get(pairKey(normA, normB));
        return reason != null ? Optional.of(new PartialMatchInfo(reason)) : Optional.empty();
    }

    public boolean containsSkill(String text, String skillOrAlias) {
        if (text == null || text.isBlank() || skillOrAlias == null || skillOrAlias.isBlank()) {
            return false;
        }
        String key = skillOrAlias.trim().toLowerCase(Locale.ROOT);
        Pattern pattern = formPatterns.computeIfAbsent(key, k -> compileBoundaryPattern(skillOrAlias.trim()));
        return pattern.matcher(text).find();
    }

    public String findMatchedSnippet(String text, String skillOrAlias) {
        if (text == null || text.isBlank() || skillOrAlias == null || skillOrAlias.isBlank()) {
            return null;
        }
        String key = skillOrAlias.trim().toLowerCase(Locale.ROOT);
        Pattern pattern = formPatterns.computeIfAbsent(key, k -> compileBoundaryPattern(skillOrAlias.trim()));
        Matcher m = pattern.matcher(text);
        if (!m.find()) {
            return null;
        }
        int start = Math.max(0, m.start() - 35);
        int end = Math.min(text.length(), m.end() + 45);
        String snippet = text.substring(start, end).replaceAll("\\s+", " ").trim();
        return (start > 0 ? "..." : "") + snippet + (end < text.length() ? "..." : "");
    }

    public Collection<SkillDefinition> getAllDefinitions() {
        return Collections.unmodifiableCollection(canonicalMap.values());
    }

    private Pattern compileBoundaryPattern(String term) {
        String trimmed = term.trim();
        String escaped = Pattern.quote(trimmed);
        String lookaheadExtra = "";
        if ("React".equalsIgnoreCase(trimmed)) {
            lookaheadExtra = "(?!\\s+Native\\b)";
        } else if ("Spring".equalsIgnoreCase(trimmed)) {
            lookaheadExtra = "(?!\\s+Boot\\b)";
        }
        // Special boundary handling for C++, C#, .NET, Node.js, CI/CD, React vs React Native, Spring vs Spring Boot
        return Pattern.compile("(?<![A-Za-z0-9_+#.-])" + escaped + lookaheadExtra + "(?![A-Za-z0-9_+#])", Pattern.CASE_INSENSITIVE);
    }

    private String pairKey(String a, String b) {
        return a.toLowerCase(Locale.ROOT).trim() + "::" + b.toLowerCase(Locale.ROOT).trim();
    }
}
