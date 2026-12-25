package com.mockinterview.mock_interview.dto.auth;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ForgotPasswordRequest {

    private String resetToken;
    private String newPassword;
}