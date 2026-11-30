package com.skillproof.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The public portfolio of a student. Everything on this entity is considered
 * publishable; private material such as uploaded evidence files and reviewer
 * notes lives on {@link Evidence} and {@link VerificationDecision} instead.
 */
@Entity
@Table(name = "students", indexes = {
        @Index(name = "idx_student_slug", columnList = "slug", unique = true),
        @Index(name = "idx_student_college", columnList = "college")
})
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The public profile URL segment, for example {@code /p/ayush-raj}. */
    @Column(nullable = false, unique = true, length = 140)
    @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$", message = "Use lowercase letters, numbers and hyphens only")
    private String slug;

    @NotBlank(message = "Your name is required")
    @Size(max = 120)
    @Column(nullable = false, length = 120)
    private String name;

    @Email(message = "Enter a valid email address")
    @NotBlank
    @Column(nullable = false, unique = true, length = 190)
    private String email;

    @NotBlank(message = "Your college is required")
    @Size(max = 160)
    @Column(nullable = false, length = 160)
    private String college;

    @Size(max = 120)
    @Column(length = 120)
    private String department;

    @Size(max = 60)
    @Column(length = 60)
    private String yearOfStudy;

    @Size(max = 600, message = "Keep your biography under 600 characters")
    @Column(length = 600)
    private String bio;

    /** Free-text, comma separated. Rendered as chips. */
    @Size(max = 300)
    @Column(length = 300)
    private String interests;

    @Size(max = 500)
    @Column(length = 500)
    private String photoUrl;

    @Size(max = 300)
    @Column(length = 300)
    private String githubUrl;

    @Size(max = 300)
    @Column(length = 300)
    private String linkedinUrl;

    @Size(max = 300)
    @Column(length = 300)
    private String websiteUrl;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "student", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("name asc")
    private List<Skill> skills = new ArrayList<>();

    @OneToMany(mappedBy = "student", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("endDate desc, id desc")
    private List<Achievement> achievements = new ArrayList<>();

    protected Student() { }

    public Student(String name, String college, String email) {
        this.name = name == null ? null : name.trim();
        this.college = college == null ? null : college.trim();
        setEmail(email);
    }

    /* ---------------------------------------------------------------- views */

    public List<Skill> skillsIn(SkillGroup group) {
        return skills.stream().filter(s -> s.getCategory().getGroup() == group).toList();
    }

    public List<Achievement> achievementsOf(AchievementType type) {
        return achievements.stream().filter(a -> a.getType() == type).toList();
    }

    public long verifiedSkillCount() {
        return skills.stream().filter(Skill::isVerified).count();
    }

    public long verifiedAchievementCount() {
        return achievements.stream().filter(Achievement::isVerified).count();
    }

    public List<String> interestList() {
        if (interests == null || interests.isBlank()) return List.of();
        return java.util.Arrays.stream(interests.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .limit(12)
                .toList();
    }

    /** Initials used by the avatar when no photograph has been supplied. */
    public String initials() {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\s+");
        String first = parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase();
    }

    /* ------------------------------------------------------- accessors */

    public Long getId() { return id; }

    public String getSlug() { return slug; }

    public void setSlug(String slug) { this.slug = slug; }

    public String getName() { return name; }

    public void setName(String name) { this.name = name == null ? null : name.trim(); }

    public String getEmail() { return email; }

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim().toLowerCase();
    }

    public String getCollege() { return college; }

    public void setCollege(String college) { this.college = college == null ? null : college.trim(); }

    public String getDepartment() { return department; }

    public void setDepartment(String department) { this.department = department; }

    public String getYearOfStudy() { return yearOfStudy; }

    public void setYearOfStudy(String yearOfStudy) { this.yearOfStudy = yearOfStudy; }

    public String getBio() { return bio; }

    public void setBio(String bio) { this.bio = bio; }

    public String getInterests() { return interests; }

    public void setInterests(String interests) { this.interests = interests; }

    public String getPhotoUrl() { return photoUrl; }

    public void setPhotoUrl(String photoUrl) { this.photoUrl = photoUrl; }

    public String getGithubUrl() { return githubUrl; }

    public void setGithubUrl(String githubUrl) { this.githubUrl = githubUrl; }

    public String getLinkedinUrl() { return linkedinUrl; }

    public void setLinkedinUrl(String linkedinUrl) { this.linkedinUrl = linkedinUrl; }

    public String getWebsiteUrl() { return websiteUrl; }

    public void setWebsiteUrl(String websiteUrl) { this.websiteUrl = websiteUrl; }

    public Instant getCreatedAt() { return createdAt; }

    public List<Skill> getSkills() { return skills; }

    public List<Achievement> getAchievements() { return achievements; }
}
