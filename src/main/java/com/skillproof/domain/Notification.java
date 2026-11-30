package com.skillproof.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** An in-app message, for example telling a student a review has closed. */
@Entity
@Table(name = "notifications", indexes = @Index(name = "idx_notification_owner", columnList = "account_id"))
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    @Column(nullable = false, length = 300)
    private String message;

    @Column(length = 300)
    private String link;

    /** Design-system tone: verified, pending, rejected or neutral. */
    @Column(nullable = false, length = 20)
    private String tone = "neutral";

    @Column(nullable = false)
    private boolean seen = false;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Notification() { }

    public Notification(Account account, String message, String link, String tone) {
        this.account = account;
        this.message = message;
        this.link = link;
        this.tone = tone == null ? "neutral" : tone;
    }

    public Long getId() { return id; }

    public Account getAccount() { return account; }

    public String getMessage() { return message; }

    public String getLink() { return link; }

    public String getTone() { return tone; }

    public boolean isSeen() { return seen; }

    public void markSeen() { this.seen = true; }

    public Instant getCreatedAt() { return createdAt; }
}
