package com.skillproof.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A portfolio item: a project, a certification, an internship or a competition
 * result. The {@link AchievementType} keeps it in exactly one scoring category.
 *
 * <p>Fields that only apply to some types (for example {@code position} for a
 * competition, or {@code organisation} for an internship) are simply left null
 * for the others; the interface asks only for what the chosen type needs.
 */
@Entity
@Table(name = "achievements")
public class Achievement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AchievementType type = AchievementType.PROJECT;

    @NotBlank(message = "Give this a title")
    @Size(max = 180)
    @Column(nullable = false, length = 180)
    private String title;

    /** Issuing body, employer or organising institution, depending on type. */
    @Size(max = 180)
    @Column(length = 180)
    private String organisation;

    /** The student's role, or the position achieved in a competition. */
    @Size(max = 140)
    @Column(length = 140)
    private String roleOrPosition;

    @Size(max = 2000)
    @Column(length = 2000)
    private String description;

    /** Comma separated technologies, rendered as chips. */
    @Size(max = 300)
    @Column(length = 300)
    private String technologies;

    @Size(max = 600)
    @Column(length = 600)
    private String repositoryUrl;

    @Size(max = 600)
    @Column(length = 600)
    private String demoUrl;

    @Size(max = 600)
    @Column(length = 600)
    private String imageUrl;

    private LocalDate startDate;

    @NotNull(message = "A date is required")
    @Column(nullable = false)
    private LocalDate endDate = LocalDate.now();

    /** True when the student worked on this as part of a team. */
    @Column(nullable = false)
    private boolean teamEffort = false;

    @Size(max = 200)
    @Column(length = 200)
    private String contribution;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VerificationStatus status = VerificationStatus.UNVERIFIED;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "achievement")
    private List<Evidence> citedBy = new ArrayList<>();

    protected Achievement() { }

    public Achievement(Student student, AchievementType type, String title) {
        this.student = student;
        this.type = type;
        this.title = title;
    }

    public boolean isVerified() { return status.isVerified(); }

    public boolean isPending() { return status == VerificationStatus.PENDING; }

    public boolean isReadyToSubmit() { return status.isSubmittable(); }

    public List<String> technologyList() {
        if (technologies == null || technologies.isBlank()) return List.of();
        return Arrays.stream(technologies.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .limit(14)
                .toList();
    }

    /** "Mar 2024 to Jun 2024", or just the end date when there is no start. */
    public String period() {
        java.time.format.DateTimeFormatter fmt =
                java.time.format.DateTimeFormatter.ofPattern("MMM yyyy");
        if (startDate == null) return endDate.format(fmt);
        if (startDate.equals(endDate)) return endDate.format(fmt);
        return startDate.format(fmt) + " to " + endDate.format(fmt);
    }

    public Long getId() { return id; }

    public Student getStudent() { return student; }

    public void setStudent(Student student) { this.student = student; }

    public AchievementType getType() { return type; }

    public void setType(AchievementType type) { this.type = type; }

    public String getTitle() { return title; }

    public void setTitle(String title) { this.title = title == null ? null : title.trim(); }

    public String getOrganisation() { return organisation; }

    public void setOrganisation(String organisation) { this.organisation = organisation; }

    public String getRoleOrPosition() { return roleOrPosition; }

    public void setRoleOrPosition(String roleOrPosition) { this.roleOrPosition = roleOrPosition; }

    public String getDescription() { return description; }

    public void setDescription(String description) { this.description = description; }

    public String getTechnologies() { return technologies; }

    public void setTechnologies(String technologies) { this.technologies = technologies; }

    public String getRepositoryUrl() { return repositoryUrl; }

    public void setRepositoryUrl(String repositoryUrl) {
        this.repositoryUrl = blankToNull(repositoryUrl);
    }

    public String getDemoUrl() { return demoUrl; }

    public void setDemoUrl(String demoUrl) { this.demoUrl = blankToNull(demoUrl); }

    public String getImageUrl() { return imageUrl; }

    public void setImageUrl(String imageUrl) { this.imageUrl = blankToNull(imageUrl); }

    public LocalDate getStartDate() { return startDate; }

    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    public LocalDate getEndDate() { return endDate; }

    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

    public boolean isTeamEffort() { return teamEffort; }

    public void setTeamEffort(boolean teamEffort) { this.teamEffort = teamEffort; }

    public String getContribution() { return contribution; }

    public void setContribution(String contribution) { this.contribution = contribution; }

    public VerificationStatus getStatus() { return status; }

    /** No {@code setStatus}: unreachable from request binding by design. */
    public void applyStatus(VerificationStatus status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }

    public List<Evidence> getCitedBy() { return citedBy; }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
