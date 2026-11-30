package com.skillproof.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Append-only record of security relevant actions: verification decisions,
 * role changes, suspensions and report handling. Written by the services, read
 * only by administrators.
 */
@Entity
@Table(name = "audit_log", indexes = @Index(name = "idx_audit_at", columnList = "occurredAt"))
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Email of the account that acted, or "system" for seeded activity. */
    @Column(nullable = false, length = 190)
    private String actor;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(nullable = false, length = 600)
    private String detail;

    @Column(nullable = false, updatable = false)
    private Instant occurredAt = Instant.now();

    protected AuditLog() { }

    public AuditLog(String actor, String action, String detail) {
        this.actor = actor;
        this.action = action;
        this.detail = detail;
    }

    public Long getId() { return id; }

    public String getActor() { return actor; }

    public String getAction() { return action; }

    public String getDetail() { return detail; }

    public Instant getOccurredAt() { return occurredAt; }
}
