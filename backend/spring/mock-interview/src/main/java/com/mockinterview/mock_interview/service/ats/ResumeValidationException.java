package com.mockinterview.mock_interview.service.ats;

import org.springframework.http.HttpStatus;

public class ResumeValidationException extends RuntimeException {
    private final HttpStatus status;
    private final String errorCode;

    public ResumeValidationException(String message, HttpStatus status, String errorCode) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public ResumeValidationException(String message) {
        this(message, HttpStatus.BAD_REQUEST, "RESUME_VALIDATION_ERROR");
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
