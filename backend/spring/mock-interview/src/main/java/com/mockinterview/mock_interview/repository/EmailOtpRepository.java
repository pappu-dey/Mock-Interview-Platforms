package com.mockinterview.mock_interview.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.mockinterview.mock_interview.entity.EmailOtp;
import com.mockinterview.mock_interview.entity.OtpPurpose;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

@Repository
public interface EmailOtpRepository
        extends JpaRepository<EmailOtp, Long> {

    // TiDB resolves Hibernate's FOR UPDATE OF <alias> as a table name.
    // Lock the single email/purpose row using the portable MySQL form.
    @Query(value = """
            SELECT * FROM email_otps
            WHERE email = :email AND purpose = :purpose
            FOR UPDATE
            """, nativeQuery = true)
    Optional<EmailOtp> findForUpdate(@Param("email") String email,
                                    @Param("purpose") String purpose);

    default Optional<EmailOtp> findByEmailAndPurpose(String email, OtpPurpose purpose) {
        return findForUpdate(email, purpose.name());
    }
}
