package com.skillproof.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** A report raised against a profile, for an administrator to review. */
@Entity
@Table(name = "profile_reports")
public class ProfileReport {

    public enum State {
        OPEN("Open"), DISMISSED("Dismissed"), ACTIONED("Actioned");

        private final String label;

        State(String label) { this.label = label; }

        public String getLabel() { return label; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "subject_id", nullable = false)
    private Student subject;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id", nullable = false)
    private Account reporter;

    @NotBlank(message = "Describe the problem")
    @Size(max = 600)
    @Column(nullable = false, length = 600)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private State state = State.OPEN;

    @Column(length = 600)
    private String resolution;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected ProfileReport() { }

    public ProfileReport(Student subject, Account reporter, String reason) {
        this.subject = subject;
        this.reporter = reporter;
        this.reason = reason;
    }

    public Long getId() { return id; }

    public Student getSubject() { return subject; }

    public Account getReporter() { return reporter; }

    public String getReason() { return reason; }

    public State getState() { return state; }

    public void applyState(State state) { this.state = state; }

    public String getResolution() { return resolution; }

    public void setResolution(String resolution) { this.resolution = resolution; }

    public Instant getCreatedAt() { return createdAt; }
}
