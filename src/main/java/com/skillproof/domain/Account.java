package com.skillproof.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;

/**
 * A login identity. Separated from {@link Student} so that verifiers and
 * administrators can exist without a student portfolio, and so that nothing
 * on a public profile page can leak a password hash or a role.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Email
    @NotBlank
    @Column(nullable = false, unique = true, length = 190)
    private String email;

    /** BCrypt hash. Never a plain password, and never rendered to a template. */
    @Column(nullable = false)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.STUDENT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status = AccountStatus.ACTIVE;

    @Column(length = 120)
    private String displayName;

    /** Null for verifiers and administrators who have no student portfolio. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id")
    private Student student;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Account() { }

    public Account(String email, String passwordHash, Role role, Student student) {
        setEmail(email);
        this.password = passwordHash;
        this.role = role;
        this.student = student;
        this.displayName = student != null ? student.getName() : role.getLabel();
    }

    /** The name to show in the interface, falling back to the email local part. */
    public String resolveName() {
        if (student != null && student.getName() != null) return student.getName();
        if (displayName != null && !displayName.isBlank()) return displayName;
        return email.substring(0, email.indexOf('@') < 0 ? email.length() : email.indexOf('@'));
    }

    public boolean isActive() { return status == AccountStatus.ACTIVE; }

    public boolean canReview() { return role.canReview(); }

    public Long getId() { return id; }

    public String getEmail() { return email; }

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim().toLowerCase();
    }

    public String getPassword() { return password; }

    public void setPassword(String passwordHash) { this.password = passwordHash; }

    public Role getRole() { return role; }

    public void setRole(Role role) { this.role = role; }

    public AccountStatus getStatus() { return status; }

    public void setStatus(AccountStatus status) { this.status = status; }

    public String getDisplayName() { return displayName; }

    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public Student getStudent() { return student; }

    public void setStudent(Student student) { this.student = student; }

    public Instant getCreatedAt() { return createdAt; }
}
