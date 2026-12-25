package com.mockinterview.mock_interview.controller;

import com.mockinterview.mock_interview.dto.auth.SendOtpRequest;
import com.mockinterview.mock_interview.dto.auth.RegisterRequest;
import com.mockinterview.mock_interview.dto.auth.RegisterResponse;

import com.mockinterview.mock_interview.service.SignupOtpService;
import com.mockinterview.mock_interview.service.OtpRateLimitService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class SignupOtpController {

    private final SignupOtpService signupService;
    private final OtpRateLimitService rateLimit;

    public SignupOtpController(
            SignupOtpService signupService,
            OtpRateLimitService rateLimit) {

        this.signupService = signupService;
        this.rateLimit = rateLimit;
    }

    @PostMapping("/send-signup-otp")
    public Map<String, String> sendOtp(
            @RequestBody SendOtpRequest request,
            HttpServletRequest httpRequest) {

        String email = signupService
                .normalizeEmail(request.getEmail());

        if (!rateLimit.allow("send-ip",
                httpRequest.getRemoteAddr(), 20, 3600)
                || !rateLimit.allow("send-email", email, 5, 3600)
                || !rateLimit.allow("send-global", "all", 300, 86400)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        signupService.sendSignupOtp(email);

        return Map.of(
                "message",
                "If eligible, a verification OTP will be sent.");
    }

    @PostMapping({ "/register", "/verify-signup-otp" })
    public RegisterResponse register(
            @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest) {

        String email = signupService
                .normalizeEmail(request.getEmail());

        if (!rateLimit.allow("verify-ip",
                httpRequest.getRemoteAddr(), 100, 3600)
                || !rateLimit.allow("verify-email", email, 20, 3600)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        boolean registered = signupService.completeSignup(
                email,
                request.getPassword(),
                request.getOtp());

        if (!registered) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Registration failed. Check your verification code.");
        }

        return new RegisterResponse(
                "User registered and email verified successfully");
    }
}