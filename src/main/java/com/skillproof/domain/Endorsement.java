package com.skillproof.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * A person vouching for a skill. An endorsement is explicitly weaker than
 * verification: it can nudge a score, but it can never move a skill to
 * VERIFIED. That transition only happens through a reviewed request.
 *
 * <p>The unique constraint on (skill, endorser) is what stops endorsement
 * farming by repeat submission, and the service additionally refuses
 * self-endorsement.
 */
@Entity
@Table(name = "endorsements", uniqueConstraints = @UniqueConstraint(
        name = "uk_one_endorsement_per_person_per_skill",
        columnNames = { "skill_id", "endorser_id" }))
public class Endorsement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "skill_id", nullable = false)
    private Skill skill;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "endorser_id", nullable = false)
    private Account endorser;

    /** Snapshot of who the endorser was at the time, for the audit trail. */
    @Column(nullable = false, length = 120)
    private String endorserName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role endorserRole = Role.STUDENT;

    @Column(length = 160)
    private String endorserCollege;

    @NotBlank(message = "Say how you know this person")
    @Size(max = 120)
    @Column(nullable = false, length = 120)
    private String relationship;

    @NotBlank(message = "Add a short explanation")
    @Size(max = 500, message = "Keep the explanation under 500 characters")
    @Column(nullable = false, length = 500)
    private String comment;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Endorsement() { }

    public Endorsement(Skill skill, Account endorser, String relationship, String comment) {
        this.skill = skill;
        this.endorser = endorser;
        this.endorserName = endorser.resolveName();
        this.endorserRole = endorser.getRole();
        this.endorserCollege = endorser.getStudent() != null
                ? endorser.getStudent().getCollege()
                : null;
        this.relationship = relationship;
        this.comment = comment;
    }

    /** True when endorser and student are at the same college. */
    public boolean isSameCollegeAs(Student student) {
        return endorserCollege != null
                && student.getCollege() != null
                && endorserCollege.equalsIgnoreCase(student.getCollege());
    }

    public Long getId() { return id; }

    public Skill getSkill() { return skill; }

    public Account getEndorser() { return endorser; }

    public String getEndorserName() { return endorserName; }

    public Role getEndorserRole() { return endorserRole; }

    public String getEndorserCollege() { return endorserCollege; }

    public String getRelationship() { return relationship; }

    public String getComment() { return comment; }

    public Instant getCreatedAt() { return createdAt; }
}
