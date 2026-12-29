package com.mockinterview.mock_interview.controller;

import com.mockinterview.mock_interview.dto.profile.ProfileDto;
import com.mockinterview.mock_interview.entity.User;
import com.mockinterview.mock_interview.repository.UserRepository;
import com.mockinterview.mock_interview.service.ProfileService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService  profileService;
    private final UserRepository  userRepository;

    public ProfileController(ProfileService profileService,
                              UserRepository userRepository) {
        this.profileService = profileService;
        this.userRepository = userRepository;
    }

    /**
     * GET /api/profile
     * Returns the logged-in user's profile data.
     * Includes account verification even when the profile has not been filled out.
     */
    @GetMapping
    public ResponseEntity<ProfileDto> getProfile(
            @AuthenticationPrincipal UserDetails userDetails) {

        User user = resolveUser(userDetails);
        ProfileDto dto = profileService.getProfile(user.getUserId());
        dto.setEmailVerified(Boolean.TRUE.equals(user.getEmailVerified()));
        return ResponseEntity.ok(dto);
    }

    /**
     * PUT /api/profile
     * Creates or updates the logged-in user's profile.
     * Returns the saved ProfileDto.
     */
    @PutMapping
    public ResponseEntity<ProfileDto> saveProfile(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody ProfileDto dto) {

        User user = resolveUser(userDetails);
        ProfileDto saved = profileService.saveProfile(user.getUserId(), dto);
        saved.setEmailVerified(Boolean.TRUE.equals(user.getEmailVerified()));
        return ResponseEntity.ok(saved);
    }

    // ─── helper — look up user_id from the email stored in the JWT subject ────────
    private User resolveUser(UserDetails userDetails) {
        String email = userDetails.getUsername();   // JWT subject = email
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Authenticated user not found in DB: " + email));
    }
}
