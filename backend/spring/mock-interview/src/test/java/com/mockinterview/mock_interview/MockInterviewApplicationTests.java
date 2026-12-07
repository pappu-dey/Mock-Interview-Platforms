package com.mockinterview.mock_interview;

import com.mockinterview.mock_interview.entity.Resume;
import com.mockinterview.mock_interview.entity.Role;
import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.repository.ResumeRepository;
import com.mockinterview.mock_interview.repository.UserRepository;
import com.mockinterview.mock_interview.security.JwtService;
import com.mockinterview.mock_interview.service.ats.ResumeAnalysisQuota;
import com.mockinterview.mock_interview.service.ats.ResumeValidationException;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "resume.analysis.daily-limit=1",
        "spring.datasource.url=jdbc:h2:mem:mockinterview;MODE=MySQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "cloudinary.url=cloudinary://test:test@test",
        "jwt.secret=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
@AutoConfigureMockMvc
class MockInterviewApplicationTests {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired ResumeRepository resumes;
    @Autowired JwtService jwt;
    @Autowired UserDetailsService userDetails;
    @Autowired ObjectMapper mapper;
    @Autowired ResumeAnalysisQuota quota;


    @Test
    void contextLoads() {
    }


    @Test
    void atsReportIsCachedAndVisibleOnlyToItsOwner() throws Exception {
        User owner = createUser("ats-owner@example.test");
        User other = createUser("ats-other@example.test");
        String ownerToken = token(owner);
        String otherToken = token(other);

        Resume ownedFile = new Resume();
        ownedFile.setUserId(owner.getUserId());
        ownedFile.setResumeUrl("https://example.test/fixture.pdf");
        int resumeId = resumes.save(ownedFile).getResumeId();

        mvc.perform(get("/api/resume/analysis/history")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/resume/{id}/content", resumeId).header("Authorization", otherToken))
                .andExpect(status().isForbidden());

        String request = mapper.writeValueAsString(java.util.Map.of(
                "analysisMode", "JOB_SPECIFIC", "candidateLevel", "FRESHER", "aiConsent", false,
                "targetRole", "Java Developer", "jobDescription", "Required: Java and SQL.",
                "resumeText", """
                Riya Shah
                riya@example.test
                EDUCATION
                Bachelor of Science in Computer Science
                SKILLS
                Java, SQL
                PROJECTS
                Built a Java application and wrote SQL queries for a campus library.
                """));

        var first = mvc.perform(post("/api/resume/analyze").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cached").value(false))
                .andExpect(jsonPath("$.aiUsed").value(false))
                .andExpect(jsonPath("$.skillAnalysis.matchedRequiredSkills.length()").value(2))
                .andReturn();
        long reportId = mapper.readTree(first.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(post("/api/resume/analyze").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cached").value(true))
                .andExpect(jsonPath("$.id").value(reportId));
        mvc.perform(get("/api/resume/analysis/{id}", reportId).header("Authorization", otherToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/resume/analysis/history").header("Authorization", ownerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(delete("/api/resume/analysis/{id}", reportId).header("Authorization", ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/resume/analyze").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));
        mvc.perform(get("/api/resume/analysis/{id}", reportId).header("Authorization", ownerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void chargesRewriteAttemptsSeparatelyAndPersistsTheirLimit() {
        User owner = createUser("ats-quotas@example.test");
        quota.consumeRewrite(owner.getUserId(), 1);
        assertThrows(ResumeValidationException.class, () -> quota.consumeRewrite(owner.getUserId(), 1));
    }

    private User createUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPassword("unused-test-password");
        user.setRole(Role.STUDENT);
        return users.save(user);
    }

    private String token(User user) {
        return "Bearer " + jwt.generateToken(userDetails.loadUserByUsername(user.getEmail()));
    }
}
