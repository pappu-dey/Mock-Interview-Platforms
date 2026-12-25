package com.mockinterview.mock_interview.service;

import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.entity.Role;
import com.mockinterview.mock_interview.entity.OtpPurpose;
import com.mockinterview.mock_interview.repository.UserRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final UserRepository userRepository;
    private final OtpService otpService;
    private final SignupOtpService signupService;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(
            UserRepository userRepository,
            OtpService otpService,
            SignupOtpService signupService,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate) {

        this.userRepository = userRepository;
        this.otpService = otpService;
        this.signupService = signupService;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
    }

    private boolean isEligible(User user) {

        return user != null
                && Boolean.TRUE.equals(user.getActive())
                && Boolean.TRUE.equals(user.getEmailVerified())
                && user.getRole() == Role.STUDENT;
    }

    public void sendResetOtp(String email) {

        email = signupService.normalizeEmail(email);

        User user = userRepository.findByEmail(email)
                .orElse(null);

        if (!isEligible(user)) {
            return;
        }

        try {
            otpService.sendOtp(
                    email, "User", OtpPurpose.RESET_PASSWORD);
        } catch (RuntimeException e) {
            log.warn("Password reset OTP delivery failed: {}",
                    e.getClass().getSimpleName());
        }
    }

    private String generateResetToken() {

        byte[] bytes = new byte[32];

        random.nextBytes(bytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);
    }

    private String hashToken(String token) {

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(
                            token.getBytes(StandardCharsets.UTF_8)));

        } catch (Exception e) {
            throw new IllegalStateException("Token hashing failed", e);
        }
    }

    @Transactional
    public String verifyResetOtp(String email, String otp) {

        email = signupService.normalizeEmail(email);

        User user = userRepository.findByEmail(email)
                .orElse(null);

        if (!isEligible(user) ||
                !otpService.verifyOtp(
                        email, otp, OtpPurpose.RESET_PASSWORD)) {

            return null;
        }

        String token = generateResetToken();

        jdbcTemplate.update("""
                INSERT INTO password_reset_tokens
                (user_id, token_hash, auth_version, expires_at)
                VALUES (?, ?, ?, UTC_TIMESTAMP() + INTERVAL 10 MINUTE)
                ON DUPLICATE KEY UPDATE
                token_hash = VALUES(token_hash),
                auth_version = VALUES(auth_version),
                expires_at = VALUES(expires_at)
                """,
                user.getUserId(),
                hashToken(token),
                user.getAuthVersion());

        return token;
    }

    private record ResetGrant(int userId, long authVersion) {
    }

    @Transactional
    public boolean resetPassword(String token, String newPassword) {

        if (token == null ||
                !token.matches("[A-Za-z0-9_-]{43}")) {
            return false;
        }

        if (newPassword == null || newPassword.length() < 15
                || newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid password length");
        }

        String tokenHash = hashToken(token);

        ResetGrant grant = jdbcTemplate.query("""
                SELECT user_id, auth_version
                FROM password_reset_tokens
                WHERE token_hash = ?
                AND expires_at > UTC_TIMESTAMP()
                FOR UPDATE
                """,
                rs -> rs.next()
                        ? new ResetGrant(
                                rs.getInt("user_id"),
                                rs.getLong("auth_version"))
                        : null,
                tokenHash);

        if (grant == null) {
            return false;
        }

        int updated = jdbcTemplate.update("""
                UPDATE users
                SET password = ?, auth_version = auth_version + 1
                WHERE user_id = ?
                AND auth_version = ?
                AND account_active = TRUE
                AND email_verified = TRUE
                AND role = 'STUDENT'
                """,
                passwordEncoder.encode(newPassword),
                grant.userId(),
                grant.authVersion());

        jdbcTemplate.update("""
                DELETE FROM password_reset_tokens
                WHERE token_hash = ?
                """, tokenHash);

        return updated == 1;
    }
}