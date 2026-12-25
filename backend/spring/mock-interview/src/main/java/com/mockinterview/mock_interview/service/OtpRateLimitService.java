package com.mockinterview.mock_interview.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OtpRateLimitService {

    private final JdbcTemplate jdbcTemplate;

    public OtpRateLimitService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public boolean allow(String scope, String subject,
            int limit, long windowSeconds) {

        long now = System.currentTimeMillis() / 1000;
        long windowStart = (now / windowSeconds) * windowSeconds;

        jdbcTemplate.update("""
                INSERT INTO otp_rate_limits
                (scope, subject_hash, window_start, request_count)
                VALUES (?, SHA2(?, 256), ?, 1)
                ON DUPLICATE KEY UPDATE
                request_count = LEAST(request_count + 1, ?)
                """,
                scope, subject, windowStart, limit + 1);

        Integer count = jdbcTemplate.queryForObject("""
                SELECT request_count
                FROM otp_rate_limits
                WHERE scope = ?
                AND subject_hash = SHA2(?, 256)
                AND window_start = ?
                """,
                Integer.class,
                scope, subject, windowStart);

        return count != null && count <= limit;
    }
}