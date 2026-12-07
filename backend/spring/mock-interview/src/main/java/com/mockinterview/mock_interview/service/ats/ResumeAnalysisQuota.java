package com.mockinterview.mock_interview.service.ats;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;

@Service
public class ResumeAnalysisQuota {
    private final JdbcTemplate jdbc;

    public ResumeAnalysisQuota(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void lockAnalysis(Integer userId) {
        try {
            jdbc.queryForObject("SELECT user_id FROM users WHERE user_id = ? FOR UPDATE NOWAIT", Integer.class, userId);
        } catch (DataAccessException ex) {
            boolean mysqlNoWaitConflict = ex.getMostSpecificCause() instanceof SQLException sql
                    && sql.getErrorCode() == 3572;
            if (!(ex instanceof PessimisticLockingFailureException) && !mysqlNoWaitConflict) {
                throw ex;
            }
            throw new ResumeValidationException("A resume operation is already running.", HttpStatus.CONFLICT,
                    "ANALYSIS_IN_PROGRESS");
        }
    }

    public void consumeAnalysis(Integer userId, int limit) {
        consume(userId, limit, "ANALYSIS");
    }

    @Transactional
    public void consumeRewrite(Integer userId, int limit) {
        lockAnalysis(userId);
        consume(userId, limit, "REWRITE");
    }

    private void consume(Integer userId, int limit, String operation) {
        LocalDate day = LocalDate.now(ZoneOffset.UTC);
        Integer used = jdbc.query(
                "SELECT attempts FROM resume_operation_quota WHERE user_id = ? AND quota_day = ? AND operation = ?",
                rs -> rs.next() ? rs.getInt(1) : null, userId, day, operation);
        if ((used == null ? 0 : used) >= limit) {
            throw new ResumeValidationException("The daily resume operation limit has been reached.",
                    HttpStatus.TOO_MANY_REQUESTS, "DAILY_LIMIT_EXCEEDED");
        }
        if (used == null) {
            jdbc.update("INSERT INTO resume_operation_quota (user_id, quota_day, operation, attempts) VALUES (?, ?, ?, 1)",
                    userId, day, operation);
        } else {
            jdbc.update("UPDATE resume_operation_quota SET attempts = attempts + 1 WHERE user_id = ? AND quota_day = ? AND operation = ?",
                    userId, day, operation);
        }
        jdbc.update("DELETE FROM resume_operation_quota WHERE user_id = ? AND quota_day < ?", userId, day);
    }
}
