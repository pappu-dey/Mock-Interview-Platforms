package com.mockinterview.mock_interview.service;

import com.mockinterview.mock_interview.dto.auth.LoginResponse;
import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.entity.Role;
import com.mockinterview.mock_interview.entity.Profile;
import com.mockinterview.mock_interview.entity.OtpPurpose;
import com.mockinterview.mock_interview.repository.UserRepository;
import com.mockinterview.mock_interview.repository.ProfileRepository;
import com.mockinterview.mock_interview.security.JwtService;

import org.springframework.stereotype.Service;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.mail.internet.InternetAddress;
import java.util.Locale;

@Service
public class OtpLoginService {

    private static final Logger log = LoggerFactory.getLogger(OtpLoginService.class);

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final OtpService otpService;
    private final OtpRateLimitService rateLimit;
    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    public OtpLoginService(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            OtpService otpService,
            OtpRateLimitService rateLimit,
            JwtService jwtService,
            UserDetailsService userDetailsService) {

        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.otpService = otpService;
        this.rateLimit = rateLimit;
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    private String normalizeEmail(String email) {

        if (email == null || email.length() > 254) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid email");
        }

        String normalized = email.trim().toLowerCase(Locale.ROOT);

        try {
            InternetAddress address = new InternetAddress(normalized, true);

            address.validate();

            if (!normalized.equals(address.getAddress())) {
                throw new IllegalArgumentException();
            }

        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid email");
        }

        return normalized;
    }

    private boolean isEligible(User user) {

        return user != null
                && Boolean.TRUE.equals(user.getActive())
                && Boolean.TRUE.equals(user.getEmailVerified())
                && user.getRole() == Role.STUDENT;
    }

    public void sendLoginOtp(String email, String ip) {

        email = normalizeEmail(email);

        if (!rateLimit.allow("send-ip", ip, 20, 3600)
                || !rateLimit.allow("send-email", email, 5, 3600)
                || !rateLimit.allow("send-global", "all", 300, 86400)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Please try again later");
        }

        User user = userRepository.findByEmail(email)
                .orElse(null);

        if (!isEligible(user)) {
            return;
        }

        String fullName = profileRepository
                .findByUser_UserId(user.getUserId())
                .map(Profile::getFullName)
                .filter(name -> !name.isBlank())
                .orElse("User");

        try {
            otpService.sendOtp(
                    email, fullName, OtpPurpose.LOGIN);
        } catch (RuntimeException e) {
            log.warn("Login OTP delivery was not completed: {}",
                    e.getClass().getSimpleName());
        }
    }

    public LoginResponse verifyLoginOtp(
            String email, String otp, String ip) {

        email = normalizeEmail(email);

        if (!rateLimit.allow("verify-ip", ip, 100, 3600)
                || !rateLimit.allow("verify-email", email, 20, 3600)) {

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS);
        }

        User user = userRepository.findByEmail(email)
                .orElse(null);

        if (!isEligible(user) ||
                !otpService.verifyOtp(email, otp, OtpPurpose.LOGIN)) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid or expired OTP");
        }

        // Recheck account eligibility before issuing JWT
        user = userRepository.findByEmail(email).orElse(null);

        if (!isEligible(user)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED);
        }

        UserDetails userDetails = userDetailsService
                .loadUserByUsername(user.getEmail());

        if (!userDetails.isEnabled()
                || !userDetails.isAccountNonLocked()
                || !userDetails.isAccountNonExpired()
                || !userDetails.isCredentialsNonExpired()) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED);
        }

        String token = jwtService.generateToken(userDetails);

        String fullName = profileRepository
                .findByUser_UserId(user.getUserId())
                .map(Profile::getFullName)
                .orElse("");

        return new LoginResponse(
                token,
                "Login successful",
                user.getRole().name(),
                fullName);
    }
}