package com.mockinterview.mock_interview.controller;

import com.mockinterview.mock_interview.dto.auth.SendOtpRequest;
import com.mockinterview.mock_interview.dto.auth.VerifyOtpRequest;
import com.mockinterview.mock_interview.dto.auth.LoginResponse;
import com.mockinterview.mock_interview.service.OtpLoginService;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class OtpLoginController {

    private final OtpLoginService otpLoginService;

    public OtpLoginController(OtpLoginService otpLoginService) {
        this.otpLoginService = otpLoginService;
    }

    @PostMapping("/send-login-otp")
    public ResponseEntity<Map<String, String>> sendOtp(
            @RequestBody SendOtpRequest request,
            HttpServletRequest httpRequest) {

        otpLoginService.sendLoginOtp(
                request.getEmail(),
                httpRequest.getRemoteAddr());

        return ResponseEntity.ok(Map.of(
                "message",
                "If your account is eligible, an OTP will be sent."));
    }

    @PostMapping("/verify-login-otp")
    public ResponseEntity<LoginResponse> verifyOtp(
            @RequestBody VerifyOtpRequest request,
            HttpServletRequest httpRequest) {

        return ResponseEntity.ok(
                otpLoginService.verifyLoginOtp(
                        request.getEmail(),
                        request.getOtp(),
                        httpRequest.getRemoteAddr()));
    }
}