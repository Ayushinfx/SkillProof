package com.skillproof.domain;

import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * One reputation reading for one student on one day, used to draw the growth
 * chart. At most one row per student per day, so repeated recalculation on the
 * same day overwrites rather than accumulates.
 */
@Entity
@Table(name = "reputation_snapshots", uniqueConstraints = @UniqueConstraint(
        name = "uk_snapshot_per_day", columnNames = { "student_id", "capturedOn" }))
public class ReputationSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @Column(nullable = false)
    private LocalDate capturedOn;

    @Column(nullable = false)
    private int total;

    @Column(nullable = false)
    private int verifiedSkills;

    @Column(nullable = false)
    private int verifiedAchievements;

    protected ReputationSnapshot() { }

    public ReputationSnapshot(Student student, LocalDate capturedOn, int total,
                              int verifiedSkills, int verifiedAchievements) {
        this.student = student;
        this.capturedOn = capturedOn;
        this.total = total;
        this.verifiedSkills = verifiedSkills;
        this.verifiedAchievements = verifiedAchievements;
    }

    public Long getId() { return id; }

    public Student getStudent() { return student; }

    public LocalDate getCapturedOn() { return capturedOn; }

    public int getTotal() { return total; }

    public void setTotal(int total) { this.total = total; }

    public int getVerifiedSkills() { return verifiedSkills; }

    public void setVerifiedSkills(int verifiedSkills) { this.verifiedSkills = verifiedSkills; }

    public int getVerifiedAchievements() { return verifiedAchievements; }

    public void setVerifiedAchievements(int v) { this.verifiedAchievements = v; }
}
