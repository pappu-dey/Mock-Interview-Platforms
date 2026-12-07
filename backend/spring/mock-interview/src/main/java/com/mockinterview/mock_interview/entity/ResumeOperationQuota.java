package com.mockinterview.mock_interview.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;

@Entity
@Table(name = "resume_operation_quota")
@IdClass(ResumeOperationQuota.Key.class)
public class ResumeOperationQuota {
    @Id @Column(name = "user_id")
    private Integer userId;
    @Id @Column(name = "quota_day")
    private LocalDate quotaDay;
    @Id @Column(length = 16)
    private String operation;
    @Column(nullable = false)
    private int attempts;

    public record Key(Integer userId, LocalDate quotaDay, String operation) implements Serializable {}
}
