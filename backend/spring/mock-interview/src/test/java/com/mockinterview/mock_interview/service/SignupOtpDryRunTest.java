package com.mockinterview.mock_interview.service;

import com.mockinterview.mock_interview.config.DataInitializer;
import com.mockinterview.mock_interview.entity.OtpPurpose;
import jakarta.mail.Session;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.assertFalse;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.mockinterview.mock_interview.repository.EmailOtpRepository;

@SpringBootTest(properties = {"spring.jpa.hibernate.ddl-auto=none", "spring.sql.init.mode=never",
        "spring.jpa.show-sql=false", "logging.level.root=OFF"})
@EnabledIfSystemProperty(named = "otp.dryRun", matches = "true")
@Transactional
class SignupOtpDryRunTest {
    @MockitoBean DataInitializer initializer;
    @MockitoBean JavaMailSender mail;
    @Autowired OtpService otp;
    @Autowired EmailOtpRepository records;

    private String body(Part part) throws Exception {
        if (part.getContent() instanceof Multipart parts) {
            return body(parts.getBodyPart(0));
        }
        return (String) part.getContent();
    }

    @Autowired SignupOtpService signup;

    @Test
    void failedMailDoesNotReportSuccess() {
        when(mail.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new org.springframework.mail.MailSendException("Simulated failure"))
                .when(mail).send(any(MimeMessage.class));
        var error = assertThrows(ResponseStatusException.class,
                () -> signup.sendSignupOtp("failure-dry-run@example.invalid"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    @ParameterizedTest
    @EnumSource(OtpPurpose.class)
    void renderAndVerifyWithoutSendingOrCommitting(OtpPurpose purpose) throws Exception {
        MimeMessage message = new MimeMessage((Session) null);
        when(mail.createMimeMessage()).thenReturn(message);
        String email = "signup-dry-run@example.invalid";
        if (purpose == OtpPurpose.SIGNUP) signup.sendSignupOtp(email);
        else otp.sendOtp(email, "User", purpose);
        verify(mail).send(message);
        var match = Pattern.compile(">\\s*([0-9]{6})\\s*</h1>").matcher(body(message));
        assertTrue(match.find(), "Expected a verification code in the rendered email");
        assertTrue(otp.verifyOtp(email, match.group(1), purpose));
        assertFalse(otp.verifyOtp(email, match.group(1), purpose));
        assertTrue(records.findByEmailAndPurpose(email, purpose).isPresent());
    }
}
