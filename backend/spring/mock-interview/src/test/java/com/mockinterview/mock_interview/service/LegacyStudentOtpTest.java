package com.mockinterview.mock_interview.service;

import com.mockinterview.mock_interview.controller.EmailVerificationController;
import com.mockinterview.mock_interview.controller.ProfileController;
import com.mockinterview.mock_interview.dto.auth.VerifyOtpRequest;
import com.mockinterview.mock_interview.dto.profile.ProfileDto;
import com.mockinterview.mock_interview.entity.OtpPurpose;
import com.mockinterview.mock_interview.entity.Role;
import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.repository.ProfileRepository;
import com.mockinterview.mock_interview.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LegacyStudentOtpTest {
    @Test
    void loginDeliveryRequiresVerifiedActiveStudent() {
        String email = "student@example.test";
        String ip = "127.0.0.1";
        User student = new User();
        student.setUserId(1);
        student.setEmail(email);
        student.setRole(Role.STUDENT);
        UserRepository users = mock(UserRepository.class);
        when(users.findByEmail(email)).thenReturn(Optional.of(student));
        OtpService otp = mock(OtpService.class);
        OtpRateLimitService limits = mock(OtpRateLimitService.class);
        when(limits.allow(anyString(), anyString(), anyInt(), anyLong())).thenReturn(true);
        OtpLoginService login = new OtpLoginService(users, mock(ProfileRepository.class),
                otp, limits, null, null);
        ProfileService profiles = mock(ProfileService.class);
        when(profiles.getProfile(1)).thenAnswer(call -> new ProfileDto());
        ProfileController profile = new ProfileController(profiles, users);
        UserDetails principal = mock(UserDetails.class);
        when(principal.getUsername()).thenReturn(email);
        assertFalse(profile.getProfile(principal).getBody().getEmailVerified());
        login.sendLoginOtp(email, ip);
        verifyNoInteractions(otp);

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn(ip);
        EmailVerificationController verification = new EmailVerificationController(users, otp, limits);
        verification.send(() -> email, request);
        verify(otp).sendOtp(email, "User", OtpPurpose.EMAIL_VERIFICATION);
        VerifyOtpRequest code = mock(VerifyOtpRequest.class);
        when(code.getOtp()).thenReturn("012345");
        when(otp.verifyOtp(email, code.getOtp(), OtpPurpose.EMAIL_VERIFICATION)).thenReturn(true);
        verification.verify(() -> email, code, request);
        verify(users).save(student);
        assertTrue(profile.getProfile(principal).getBody().getEmailVerified());

        login.sendLoginOtp(email, ip);
        student.setActive(false);
        login.sendLoginOtp(email, ip);
        verify(otp, times(1)).sendOtp(email, "User", OtpPurpose.LOGIN);
    }
}
