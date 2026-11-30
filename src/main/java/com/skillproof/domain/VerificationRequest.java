package com.skillproof.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A review task. Exactly one of {@code skill} or {@code achievement} is set;
 * {@link #getSubjectType()} says which, and the service enforces the invariant.
 *
 * <p>Two nullable foreign keys were chosen over a generic subject id so that the
 * database still enforces referential integrity, and so a reviewer queue can be
 * fetched with an ordinary join rather than a polymorphic lookup.
 */
@Entity
@Table(name = "verification_requests", indexes = {
        @Index(name = "idx_request_status", columnList = "status"),
        @Index(name = "idx_request_category", columnList = "category")
})
public class VerificationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubjectType subjectType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "skill_id")
    private Skill skill;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "achievement_id")
    private Achievement achievement;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    /**
     * The scope this request falls under. Verifiers are assigned categories,
     * and only see requests inside their scope.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private SkillCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VerificationStatus status = VerificationStatus.PENDING;

    @Column(length = 600)
    private String note;

    @Column(nullable = false, updatable = false)
    private Instant submittedAt = Instant.now();

    private Instant closedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "closed_by_id")
    private Account closedBy;

    @OneToMany(mappedBy = "request", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("decidedAt asc")
    private List<VerificationDecision> decisions = new ArrayList<>();

    protected VerificationRequest() { }

    public static VerificationRequest forSkill(Skill skill, String note) {
        VerificationRequest r = new VerificationRequest();
        r.subjectType = SubjectType.SKILL;
        r.skill = skill;
        r.student = skill.getStudent();
        r.category = skill.getCategory();
        r.note = note;
        return r;
    }

    public static VerificationRequest forAchievement(Achievement achievement,
                                                     SkillCategory category,
                                                     String note) {
        VerificationRequest r = new VerificationRequest();
        r.subjectType = SubjectType.ACHIEVEMENT;
        r.achievement = achievement;
        r.student = achievement.getStudent();
        r.category = category;
        r.note = note;
        return r;
    }

    /** What is under review, for headings and queue rows. */
    public String subjectTitle() {
        return subjectType == SubjectType.SKILL ? skill.getName() : achievement.getTitle();
    }

    public String subjectDetail() {
        return subjectType == SubjectType.SKILL
                ? skill.getLevel().getLabel() + " " + skill.getCategory().getLabel()
                : achievement.getType().getLabel();
    }

    public boolean isOpen() { return status == VerificationStatus.PENDING; }

    /** Evidence a reviewer should look at. Achievements expose their own links. */
    public List<Evidence> reviewableEvidence() {
        return subjectType == SubjectType.SKILL ? skill.getEvidence() : achievement.getCitedBy();
    }

    public Long getId() { return id; }

    public SubjectType getSubjectType() { return subjectType; }

    public Skill getSkill() { return skill; }

    public Achievement getAchievement() { return achievement; }

    public Student getStudent() { return student; }

    public SkillCategory getCategory() { return category; }

    public VerificationStatus getStatus() { return status; }

    public void applyStatus(VerificationStatus status) { this.status = status; }

    public String getNote() { return note; }

    public void setNote(String note) { this.note = note; }

    public Instant getSubmittedAt() { return submittedAt; }

    public Instant getClosedAt() { return closedAt; }

    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }

    public Account getClosedBy() { return closedBy; }

    public void setClosedBy(Account closedBy) { this.closedBy = closedBy; }

    public List<VerificationDecision> getDecisions() { return decisions; }
}
