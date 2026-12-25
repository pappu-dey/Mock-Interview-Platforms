package com.mockinterview.mock_interview.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.mockinterview.mock_interview.entity.EmailOtp;
import com.mockinterview.mock_interview.entity.OtpPurpose;

import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.util.Optional;

@Repository
public interface EmailOtpRepository
        extends JpaRepository<EmailOtp, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EmailOtp> findByEmailAndPurpose(
            String email,
            OtpPurpose purpose);
}