package com.mockinterview.mock_interview.repository;

import com.mockinterview.mock_interview.entity.ResumeAnalysis;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ResumeAnalysisRepository extends JpaRepository<ResumeAnalysis, Long> {

    Optional<ResumeAnalysis> findByIdAndUserId(Long id, Integer userId);

    Page<ResumeAnalysis> findByUserIdOrderByCreatedAtDesc(Integer userId, Pageable pageable);

    Optional<ResumeAnalysis> findFirstByUserIdAndCacheKeyAndStatusInOrderByCreatedAtDesc(
            Integer userId, String cacheKey, List<String> statuses);

    long countByUserIdAndCreatedAtAfter(Integer userId, LocalDateTime after);

    void deleteByIdAndUserId(Long id, Integer userId);
}
