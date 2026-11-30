package com.skillproof.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A claimed skill. Carries its own verification status, which is why adding a
 * second skill never changes the standing of the first one.
 *
 * <p>{@code status} is deliberately not settable from any web binding: it is
 * mutated only by the verification service.
 */
@Entity
@Table(name = "skills", uniqueConstraints = @UniqueConstraint(
        name = "uk_skill_per_student", columnNames = { "student_id", "normalisedName" }))
public class Skill {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @NotBlank(message = "Name the skill")
    @Size(max = 80)
    @Column(nullable = false, length = 80)
    private String name;

    /** Lowercase form used for the uniqueness constraint and for ranking lookups. */
    @Column(nullable = false, length = 80)
    private String normalisedName;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private SkillCategory category;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SkillLevel level = SkillLevel.BASIC;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VerificationStatus status = VerificationStatus.UNVERIFIED;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "skill", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("completedOn desc, id desc")
    private List<Evidence> evidence = new ArrayList<>();

    @OneToMany(mappedBy = "skill", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt desc")
    private List<Endorsement> endorsements = new ArrayList<>();

    protected Skill() { }

    public Skill(Student student, String name, SkillCategory category, SkillLevel level) {
        this.student = student;
        setName(name);
        this.category = category;
        this.level = level;
    }

    public boolean isVerified() { return status.isVerified(); }

    public boolean isPending() { return status == VerificationStatus.PENDING; }

    /** Evidence that a reviewer has accepted as proof. */
    public List<Evidence> verifiedEvidence() {
        return evidence.stream().filter(Evidence::isVerified).toList();
    }

    /** A request can only be opened when there is something to review. */
    public boolean isReadyToSubmit() {
        return status.isSubmittable() && !evidence.isEmpty();
    }

    public Long getId() { return id; }

    public Student getStudent() { return student; }

    public void setStudent(Student student) { this.student = student; }

    public String getName() { return name; }

    public void setName(String name) {
        this.name = name == null ? null : name.trim();
        this.normalisedName = this.name == null ? null : this.name.toLowerCase();
    }

    public String getNormalisedName() { return normalisedName; }

    public SkillCategory getCategory() { return category; }

    public void setCategory(SkillCategory category) { this.category = category; }

    public SkillLevel getLevel() { return level; }

    public void setLevel(SkillLevel level) { this.level = level; }

    public VerificationStatus getStatus() { return status; }

    /**
     * Deliberately not named {@code setStatus}. Spring's request data binder
     * matches on the JavaBean property name, so with no {@code setStatus}
     * method no HTTP parameter can ever move a skill to VERIFIED. Only
     * {@code VerificationService} calls this.
     */
    public void applyStatus(VerificationStatus status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }

    public List<Evidence> getEvidence() { return evidence; }

    public List<Endorsement> getEndorsements() { return endorsements; }
}
