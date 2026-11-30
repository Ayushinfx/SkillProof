package com.skillproof.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A single piece of proof attached to a {@link Skill}, and optionally citing an
 * {@link Achievement} it came out of.
 *
 * <p>Evidence may be a link, an uploaded document, or both. The uploaded file is
 * referenced by an opaque stored name, never by the name the browser supplied,
 * and it is served only through the controlled download endpoint.
 */
@Entity
@Table(name = "evidence")
public class Evidence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "skill_id", nullable = false)
    private Skill skill;

    /** Denormalised owner, so access checks never need to walk the skill. */
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    /** Optional: the portfolio item this proof came from. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "achievement_id")
    private Achievement achievement;

    @NotBlank(message = "Give the evidence a title")
    @Size(max = 160)
    @Column(nullable = false, length = 160)
    private String title;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EvidenceKind kind = EvidenceKind.PROJECT;

    @Size(max = 1000)
    @Column(length = 1000)
    private String description;

    @Size(max = 600)
    @Column(length = 600)
    private String url;

    /** Opaque stored filename inside the upload directory. Not user supplied. */
    @Column(length = 200)
    private String storedFile;

    /** The original filename, shown to reviewers only. */
    @Column(length = 260)
    private String originalFilename;

    @Column(length = 120)
    private String contentType;

    private long fileSize;

    /**
     * Assigned by a reviewer. Starts at SELF so that merely uploading a file
     * can never make a claim look proven.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EvidenceTier tier = EvidenceTier.SELF;

    @Min(1) @Max(5)
    @Column(nullable = false)
    private int complexity = 1;

    @NotNull(message = "When was this completed?")
    @PastOrPresent(message = "Evidence cannot be completed in the future")
    @Column(nullable = false)
    private LocalDate completedOn = LocalDate.now();

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Evidence() { }

    public Evidence(Skill skill, String title, EvidenceKind kind) {
        this.skill = skill;
        this.student = skill.getStudent();
        this.title = title;
        this.kind = kind;
    }

    public boolean isVerified() { return tier.isVerified(); }

    public boolean hasFile() { return storedFile != null && !storedFile.isBlank(); }

    public boolean hasLink() { return url != null && !url.isBlank(); }

    /** Human readable size for the reviewer interface. */
    public String readableSize() {
        if (fileSize <= 0) return "";
        if (fileSize < 1024) return fileSize + " B";
        if (fileSize < 1024 * 1024) return Math.round(fileSize / 1024.0) + " KB";
        return String.format("%.1f MB", fileSize / (1024.0 * 1024.0));
    }

    public Long getId() { return id; }

    public Skill getSkill() { return skill; }

    public void setSkill(Skill skill) {
        this.skill = skill;
        if (skill != null) this.student = skill.getStudent();
    }

    public Student getStudent() { return student; }

    public void setStudent(Student student) { this.student = student; }

    public Achievement getAchievement() { return achievement; }

    public void setAchievement(Achievement achievement) { this.achievement = achievement; }

    public String getTitle() { return title; }

    public void setTitle(String title) { this.title = title == null ? null : title.trim(); }

    public EvidenceKind getKind() { return kind; }

    public void setKind(EvidenceKind kind) { this.kind = kind; }

    public String getDescription() { return description; }

    public void setDescription(String description) { this.description = description; }

    public String getUrl() { return url; }

    public void setUrl(String url) {
        this.url = url == null || url.isBlank() ? null : url.trim();
    }

    public String getStoredFile() { return storedFile; }

    public void setStoredFile(String storedFile) { this.storedFile = storedFile; }

    public String getOriginalFilename() { return originalFilename; }

    public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }

    public String getContentType() { return contentType; }

    public void setContentType(String contentType) { this.contentType = contentType; }

    public long getFileSize() { return fileSize; }

    public void setFileSize(long fileSize) { this.fileSize = fileSize; }

    public EvidenceTier getTier() { return tier; }

    /**
     * No {@code setTier} exists, so no request parameter can promote evidence.
     * Only the verification service calls this.
     */
    public void applyTier(EvidenceTier tier) { this.tier = tier; }

    public int getComplexity() { return complexity; }

    public void setComplexity(int complexity) {
        this.complexity = Math.max(1, Math.min(5, complexity));
    }

    public LocalDate getCompletedOn() { return completedOn; }

    public void setCompletedOn(LocalDate completedOn) { this.completedOn = completedOn; }

    public Instant getCreatedAt() { return createdAt; }
}
