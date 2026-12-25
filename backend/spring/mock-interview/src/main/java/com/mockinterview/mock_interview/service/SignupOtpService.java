package com.mockinterview.mock_interview.service;

import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.entity.Profile;
import com.mockinterview.mock_interview.entity.Role;
import com.mockinterview.mock_interview.entity.OtpPurpose;
import com.mockinterview.mock_interview.repository.UserRepository;
import com.mockinterview.mock_interview.repository.ProfileRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.mail.internet.InternetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class SignupOtpService {

    private static final Logger log = LoggerFactory.getLogger(SignupOtpService.class);

    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final OtpService otpService;
    private final PasswordEncoder passwordEncoder;

    public SignupOtpService(
            UserRepository userRepository,
            ProfileRepository profileRepository,
            OtpService otpService,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.otpService = otpService;
        this.passwordEncoder = passwordEncoder;
    }

    public String normalizeEmail(String email) {

        if (email == null || email.length() > 254) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid email");
        }

        String value = email.trim().toLowerCase(Locale.ROOT);

        try {
            InternetAddress address = new InternetAddress(value, true);

            address.validate();

            if (!value.equals(address.getAddress())) {
                throw new IllegalArgumentException();
            }

        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid email");
        }

        return value;
    }

    public void sendSignupOtp(String email) {

        email = normalizeEmail(email);

        if (userRepository.existsByEmail(email)) {
            return;
        }

        try {
            otpService.sendOtp(
                    email,
                    "User",
                    OtpPurpose.SIGNUP);
        } catch (RuntimeException e) {
            log.warn("Signup OTP delivery not completed: {}",
                    e.getClass().getSimpleName());
        }
    }

    @Transactional
    public boolean completeSignup(
            String email, String password, String otp) {

        email = normalizeEmail(email);

        if (password == null || password.length() < 15
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password must be at least 15 characters and at most 72 UTF-8 bytes");
        }

        if (userRepository.existsByEmail(email)) {
            return false;
        }

        if (!otpService.verifyOtp(
                email, otp, OtpPurpose.SIGNUP)) {
            return false;
        }

        User user = new User();

        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(password));
        user.setRole(Role.STUDENT);
        user.setActive(true);
        user.setEmailVerified(true);

        User savedUser = userRepository.save(user);

        Profile profile = new Profile();
        profile.setUser(savedUser);
        profile.setFullName("");

        profileRepository.save(profile);

        return true;
    }
}