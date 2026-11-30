package com.skillproof.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * One immutable entry in the verification history. Every decision records who
 * made it, when, what they decided and why. Rows are never updated or deleted,
 * which is what makes the history defensible.
 */
@Entity
@Table(name = "verification_decisions")
public class VerificationDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "request_id", nullable = false)
    private VerificationRequest request;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id", nullable = false)
    private Account reviewer;

    /** Snapshot of the reviewer's name, so history survives account changes. */
    @Column(nullable = false, length = 120)
    private String reviewerName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role reviewerRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ReviewDecision decision;

    /** Required for a rejection or an information request. */
    @Column(length = 600)
    private String reason;

    /** The tier granted on approval, null otherwise. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private EvidenceTier tierGranted;

    @Column(nullable = false, updatable = false)
    private Instant decidedAt = Instant.now();

    protected VerificationDecision() { }

    public VerificationDecision(VerificationRequest request,
                                Account reviewer,
                                ReviewDecision decision,
                                String reason,
                                EvidenceTier tierGranted) {
        this.request = request;
        this.reviewer = reviewer;
        this.reviewerName = reviewer.resolveName();
        this.reviewerRole = reviewer.getRole();
        this.decision = decision;
        this.reason = reason;
        this.tierGranted = tierGranted;
    }

    public Long getId() { return id; }

    public VerificationRequest getRequest() { return request; }

    public Account getReviewer() { return reviewer; }

    public String getReviewerName() { return reviewerName; }

    public Role getReviewerRole() { return reviewerRole; }

    public ReviewDecision getDecision() { return decision; }

    public String getReason() { return reason; }

    public EvidenceTier getTierGranted() { return tierGranted; }

    public Instant getDecidedAt() { return decidedAt; }
}
