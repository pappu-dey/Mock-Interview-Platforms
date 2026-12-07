package com.mockinterview.mock_interview.service.ats;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SkillNormalizationServiceTest {

    private SkillNormalizationService service;

    @BeforeEach
    void setUp() {
        service = new SkillNormalizationService();
        service.loadDictionary();
    }

    @Test
    void normalizesCommonAliases() {
        assertEquals("JavaScript", service.normalizeSkill("JS"));
        assertEquals("TypeScript", service.normalizeSkill("ts"));
        assertEquals("React", service.normalizeSkill("React.js"));
        assertEquals("React", service.normalizeSkill("ReactJS"));
        assertEquals("Spring Boot", service.normalizeSkill("SpringBoot"));
        assertEquals("Kubernetes", service.normalizeSkill("k8s"));
        assertEquals("PostgreSQL", service.normalizeSkill("Postgres"));
        assertEquals("Object-Oriented Programming", service.normalizeSkill("OOP"));
        assertEquals("Data Structures and Algorithms", service.normalizeSkill("DSA"));
        assertEquals("CI/CD", service.normalizeSkill("Continuous Integration and Continuous Delivery"));
    }

    @Test
    void preventsIncorrectTechnologyCollisions() {
        assertFalse(service.containsSkill("Expert in JavaScript and TypeScript", "Java"));
        assertTrue(service.containsSkill("Built backend in Java 21 and Spring Boot", "Java"));

        assertFalse(service.containsSkill("Proficient in C++ and Python", "C"));
        assertTrue(service.containsSkill("Proficient in C++ and Python", "C++"));

        assertFalse(service.containsSkill("Experience with NoSQL databases like MongoDB", "SQL"));
        assertTrue(service.containsSkill("Experience with NoSQL databases like MongoDB", "NoSQL"));

        assertFalse(service.containsSkill("Mobile apps with React Native", "React"));
        assertTrue(service.containsSkill("Mobile apps with React Native", "React Native"));

        assertFalse(service.containsSkill("Used Spring Framework MVC", "Spring Boot"));
        assertFalse(service.containsSkill("Deployed on Microsoft Azure", "AWS"));
        assertFalse(service.containsSkill("Containerized with Docker", "Kubernetes"));
    }

    @Test
    void handlesSpecialSymbolSkillNames() {
        assertTrue(service.containsSkill("Skills: C++, C#, .NET, Node.js", "C++"));
        assertTrue(service.containsSkill("Skills: C++, C#, .NET, Node.js", "C#"));
        assertTrue(service.containsSkill("Skills: C++, C#, .NET, Node.js", ".NET"));
        assertTrue(service.containsSkill("Skills: C++, C#, .NET, Node.js", "Node.js"));
    }

    @Test
    void detectsJustifiedPartialRelationships() {
        assertTrue(service.findPartialRelationship("Spring Boot", "Spring Framework").isPresent());
        assertTrue(service.findPartialRelationship("MySQL", "SQL").isPresent());
        assertFalse(service.findPartialRelationship("Java", "JavaScript").isPresent());
    }
}
