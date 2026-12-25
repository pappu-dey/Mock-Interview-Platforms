package com.mockinterview.mock_interview.controller;

import com.mockinterview.mock_interview.dto.auth.SendOtpRequest;
import com.mockinterview.mock_interview.dto.auth.VerifyOtpRequest;
import com.mockinterview.mock_interview.dto.auth.ForgotPasswordRequest;
import com.mockinterview.mock_interview.service.PasswordResetService;
import com.mockinterview.mock_interview.service.OtpRateLimitService;
import com.mockinterview.mock_interview.service.SignupOtpService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class PasswordResetController {

    private final PasswordResetService resetService;
    private final OtpRateLimitService rateLimit;
    private final SignupOtpService signupService;

    public PasswordResetController(
            PasswordResetService resetService,
            OtpRateLimitService rateLimit,
            SignupOtpService signupService) {

        this.resetService = resetService;
        this.rateLimit = rateLimit;
        this.signupService = signupService;
    }

    @PostMapping("/send-reset-otp")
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

        resetService.sendResetOtp(email);

        return Map.of(
                "message",
                "If eligible, a password reset OTP will be sent.");
    }

    @PostMapping("/verify-reset-otp")
    public Map<String, String> verifyOtp(
            @RequestBody VerifyOtpRequest request,
            HttpServletRequest httpRequest) {

        String email = signupService
                .normalizeEmail(request.getEmail());

        if (!rateLimit.allow("verify-ip",
                httpRequest.getRemoteAddr(), 100, 3600)
                || !rateLimit.allow("verify-email", email, 20, 3600)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        String token = resetService.verifyResetOtp(
                email, request.getOtp());

        if (token == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid or expired OTP");
        }

        return Map.of(
                "message", "OTP verified successfully",
                "resetToken", token);
    }

    @PostMapping("/reset-password")
    public Map<String, String> resetPassword(
            @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {

        if (!rateLimit.allow("reset-ip",
                httpRequest.getRemoteAddr(), 20, 3600)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        boolean success = resetService.resetPassword(
                request.getResetToken(),
                request.getNewPassword());

        if (!success) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid or expired reset token");
        }

        return Map.of(
                "message", "Password reset successfully");
    }
}