package com.mockinterview.mock_interview.service;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;

import com.mockinterview.mock_interview.entity.EmailOtp;
import com.mockinterview.mock_interview.entity.OtpPurpose;
import com.mockinterview.mock_interview.repository.EmailOtpRepository;

import java.security.SecureRandom;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.nio.charset.StandardCharsets;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
public class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);

    private final EmailOtpRepository otpRepository;
    private final EmailService emailService;

    private final SecureRandom random = new SecureRandom();

    @Value("${app.otp.secret}")
    private String otpSecret;

    @Value("${app.otp.expiry-minutes}")
    private int expiryMinutes;

    @Value("${app.otp.resend-seconds}")
    private int resendSeconds;

    @Value("${app.otp.max-attempts}")
    private int maxAttempts;

    public OtpService(EmailOtpRepository otpRepository,
            EmailService emailService) {

        this.otpRepository = otpRepository;
        this.emailService = emailService;
    }

    private String generateOtp() {

        return String.format(Locale.ROOT, "%06d",
                random.nextInt(1000000));
    }

    private String hashOtp(String email,
            OtpPurpose purpose, String otp) {

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            SecretKeySpec key = new SecretKeySpec(
                    Base64.getDecoder().decode(otpSecret),
                    "HmacSHA256");

            mac.init(key);

            String data = email + "|" + purpose.name() + "|" + otp;

            byte[] hash = mac.doFinal(
                    data.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(hash);

        } catch (Exception e) {
            throw new IllegalStateException("OTP hashing failed", e);
        }
    }

    @Transactional
    public void sendOtp(String email, String name,
            OtpPurpose purpose) {

        try {
            issueCode(email.trim().toLowerCase(Locale.ROOT), name, purpose);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            // Avoid exposing SMTP details, recipient addresses or SQL parameters.
            Throwable cause = org.springframework.core.NestedExceptionUtils.getMostSpecificCause(ex);
            log.error("OTP delivery failed for {} ({})", purpose, cause.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to send a code right now. Please try again later.");
        }
    }

    private void issueCode(String email, String name, OtpPurpose purpose) {

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        EmailOtp record = otpRepository
                .findByEmailAndPurpose(email, purpose)
                .orElse(new EmailOtp());

        if (record.getId() != null &&
                now.isBefore(record.getCreatedAt()
                        .plusSeconds(resendSeconds))) {

            // A public retry must not disclose whether this email has a pending code.
            if (purpose != OtpPurpose.EMAIL_VERIFICATION) return;
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Please wait before requesting another OTP");
        }

        String otp = generateOtp();

        record.setEmail(email);
        record.setPurpose(purpose);
        record.setOtpHash(hashOtp(email, purpose, otp));
        record.setCreatedAt(now);
        record.setExpiresAt(now.plusMinutes(expiryMinutes));
        record.setAttempts(0);
        record.setUsed(false);

        otpRepository.saveAndFlush(record);

        String title = switch (purpose) {
            case LOGIN -> "Secure Login Verification";
            case SIGNUP -> "Verify Your Email Address";
            case RESET_PASSWORD -> "Reset Your Password";
            case EMAIL_VERIFICATION -> "Verify Your Email Address";
        };

        String description = switch (purpose) {
            case LOGIN ->
                "Use this OTP to sign in to PrepPilot.";
            case SIGNUP ->
                "Use this OTP to verify your email address.";
            case RESET_PASSWORD ->
                "Use this OTP to reset your password.";
            case EMAIL_VERIFICATION ->
                "Use this OTP to verify your PrepPilot email address.";
        };

        emailService.sendOtpEmail(
                email, name, otp, title, description);
    }

    @Transactional
    public boolean verifyOtp(String email, String otp,
            OtpPurpose purpose) {

        email = email.trim().toLowerCase(Locale.ROOT);

        EmailOtp record = otpRepository
                .findByEmailAndPurpose(email, purpose)
                .orElse(null);

        if (record == null || record.isUsed()) {
            return false;
        }

        if (!LocalDateTime.now(ZoneOffset.UTC)
                .isBefore(record.getExpiresAt())) {
            return false;
        }

        if (record.getAttempts() >= maxAttempts) {
            return false;
        }

        if (otp == null || !otp.matches("[0-9]{6}")) {
            return false;
        }

        String submittedHash = hashOtp(email, purpose, otp);

        boolean valid = MessageDigest.isEqual(
                record.getOtpHash().getBytes(StandardCharsets.UTF_8),
                submittedHash.getBytes(StandardCharsets.UTF_8));

        if (!valid) {
            record.setAttempts(record.getAttempts() + 1);
            otpRepository.save(record);
            return false;
        }

        record.setUsed(true);
        otpRepository.save(record);

        return true;
    }
}
