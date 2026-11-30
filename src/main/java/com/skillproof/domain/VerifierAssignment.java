package com.skillproof.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Grants a verifier authority over one skill category. A reviewer with no
 * assignment sees an empty queue, which is the safe default: authority has to
 * be given by an administrator, it is never implied by the role alone.
 */
@Entity
@Table(name = "verifier_assignments", uniqueConstraints = @UniqueConstraint(
        name = "uk_verifier_category", columnNames = { "verifier_id", "category" }))
public class VerifierAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "verifier_id", nullable = false)
    private Account verifier;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private SkillCategory category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "granted_by_id")
    private Account grantedBy;

    @Column(nullable = false, updatable = false)
    private Instant grantedAt = Instant.now();

    protected VerifierAssignment() { }

    public VerifierAssignment(Account verifier, SkillCategory category, Account grantedBy) {
        this.verifier = verifier;
        this.category = category;
        this.grantedBy = grantedBy;
    }

    public Long getId() { return id; }

    public Account getVerifier() { return verifier; }

    public SkillCategory getCategory() { return category; }

    public Account getGrantedBy() { return grantedBy; }

    public Instant getGrantedAt() { return grantedAt; }
}
