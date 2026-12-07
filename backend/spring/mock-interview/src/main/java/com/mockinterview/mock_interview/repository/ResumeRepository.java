package com.mockinterview.mock_interview.repository;

import com.mockinterview.mock_interview.entity.Resume;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ResumeRepository extends JpaRepository<Resume, Integer> {

    Optional<Resume> findByUserId(Integer userId);

    Optional<Resume> findFirstByUserIdOrderByUploadDateDescResumeIdDesc(Integer userId);

    List<Resume> findAllByUserIdOrderByUploadDateDescResumeIdDesc(Integer userId);

    Optional<Resume> findByResumeIdAndUserId(Integer resumeId, Integer userId);

    void deleteByUserId(Integer userId);
}
