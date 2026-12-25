package com.mockinterview.mock_interview.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class EmailServiceTest {

    @Autowired
    private EmailService emailService;

    @Test
    void testEmail() {

        emailService.sendOtpEmail(
                "deypappu144@gmail.com",
                "Pappu",
                "842619",
                "Secure Login Verification",
                "Use the OTP below to sign in to your PrepPilot account.");
    }
}