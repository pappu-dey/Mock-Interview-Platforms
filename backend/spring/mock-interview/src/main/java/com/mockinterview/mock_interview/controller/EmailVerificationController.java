package com.mockinterview.mock_interview.controller;

import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.entity.OtpPurpose;
import com.mockinterview.mock_interview.repository.UserRepository;
import com.mockinterview.mock_interview.service.OtpService;
import com.mockinterview.mock_interview.service.OtpRateLimitService;
import com.mockinterview.mock_interview.dto.auth.VerifyOtpRequest;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.security.Principal;
import java.util.Map;
import java.util.Locale;

@RestController
@RequestMapping("/api/account/email-verification")
public class EmailVerificationController {

    private final UserRepository userRepository;
    private final OtpService otpService;
    private final OtpRateLimitService rateLimit;

    public EmailVerificationController(
            UserRepository userRepository,
            OtpService otpService,
            OtpRateLimitService rateLimit) {

        this.userRepository = userRepository;
        this.otpService = otpService;
        this.rateLimit = rateLimit;
    }

    private User getCurrentUser(Principal principal) {

        return userRepository.findByEmail(principal.getName())
                .filter(user -> Boolean.TRUE.equals(user.getActive()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED));
    }

    @PostMapping("/send")
    public Map<String, String> send(
            Principal principal,
            HttpServletRequest request) {

        User user = getCurrentUser(principal);

        if (Boolean.TRUE.equals(user.getEmailVerified())) {
            return Map.of("message", "Email already verified");
        }

        String email = user.getEmail()
                .trim().toLowerCase(Locale.ROOT);

        if (!rateLimit.allow("send-ip",
                request.getRemoteAddr(), 20, 3600)
                || !rateLimit.allow("send-email", email, 5, 3600)
                || !rateLimit.allow("send-global", "all", 300, 86400)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Please try again later");
        }

        otpService.sendOtp(
                email,
                "User",
                OtpPurpose.EMAIL_VERIFICATION);

        return Map.of("message", "Verification OTP sent");
    }

    @PostMapping("/verify")
    public Map<String, String> verify(
            Principal principal,
            @RequestBody VerifyOtpRequest request,
            HttpServletRequest httpRequest) {

        User user = getCurrentUser(principal);

        String email = user.getEmail()
                .trim().toLowerCase(Locale.ROOT);

        if (!rateLimit.allow("verify-ip",
                httpRequest.getRemoteAddr(), 100, 3600)
                || !rateLimit.allow("verify-email", email, 20, 3600)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        boolean valid = otpService.verifyOtp(
                email,
                request.getOtp(),
                OtpPurpose.EMAIL_VERIFICATION);

        if (!valid) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid or expired OTP");
        }

        user.setEmailVerified(true);
        userRepository.save(user);

        return Map.of("message", "Email verified successfully");
    }
}