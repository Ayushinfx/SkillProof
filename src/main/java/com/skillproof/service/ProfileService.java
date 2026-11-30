package com.skillproof.service;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import com.skillproof.domain.*;
import com.skillproof.repo.ProfileReportRepository;
import com.skillproof.repo.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Editing a profile, resolving public profile URLs, and reporting abuse. */
@Service
public class ProfileService {

    private final StudentRepository students;
    private final ProfileReportRepository reports;
    private final AccountService accountService;
    private final AuditService audit;

    public ProfileService(StudentRepository students,
                          ProfileReportRepository reports,
                          AccountService accountService,
                          AuditService audit) {
        this.students = students;
        this.reports = reports;
        this.accountService = accountService;
        this.audit = audit;
    }

    /** The editable fields of a profile. */
    public record Edit(
            String name,
            String college,
            String department,
            String yearOfStudy,
            String bio,
            String interests,
            String photoUrl,
            String githubUrl,
            String linkedinUrl,
            String websiteUrl) {
    }

    @Transactional(readOnly = true)
    public Student bySlug(String slug) {
        return students.findBySlug(slug)
                .orElseThrow(() -> new NotFoundException("No profile at /p/" + slug));
    }

    @Transactional(readOnly = true)
    public Student byId(Long id) {
        return students.findById(id)
                .orElseThrow(() -> new NotFoundException("No profile with id " + id));
    }

    @Transactional
    public Student update(Student owner, Edit form) {
        if (form.name() == null || form.name().isBlank()) {
            throw new RuleViolationException("Your name cannot be empty.");
        }
        if (form.college() == null || form.college().isBlank()) {
            throw new RuleViolationException("Your college cannot be empty.");
        }
        if (form.bio() != null && form.bio().length() > 600) {
            throw new RuleViolationException("Keep your biography under 600 characters.");
        }

        owner.setName(form.name());
        owner.setCollege(form.college());
        owner.setDepartment(blankToNull(form.department()));
        owner.setYearOfStudy(blankToNull(form.yearOfStudy()));
        owner.setBio(blankToNull(form.bio()));
        owner.setInterests(blankToNull(form.interests()));
        owner.setPhotoUrl(EvidenceService.normaliseUrl(form.photoUrl()));
        owner.setGithubUrl(EvidenceService.normaliseUrl(form.githubUrl()));
        owner.setLinkedinUrl(EvidenceService.normaliseUrl(form.linkedinUrl()));
        owner.setWebsiteUrl(EvidenceService.normaliseUrl(form.websiteUrl()));

        // A profile with no public address yet gets one. An existing address is
        // deliberately left alone even when the name changes, so that a link
        // already shared with a recruiter keeps working. Students who want a
        // different address change it explicitly through changeSlug.
        if (owner.getSlug() == null || owner.getSlug().isBlank()) {
            owner.setSlug(accountService.uniqueSlug(owner.getName()));
        }

        return students.save(owner);
    }

    /** Lets a student choose their own public URL, if it is free. */
    @Transactional
    public Student changeSlug(Student owner, String requested) {
        String slug = AccountService.slugify(requested);
        if (slug.isBlank()) {
            throw new RuleViolationException(
                    "Use letters, numbers and hyphens for your profile address.");
        }
        if (slug.length() > 60) {
            throw new RuleViolationException("That profile address is too long.");
        }
        if (slug.equals(owner.getSlug())) {
            return owner;
        }
        if (students.existsBySlug(slug)) {
            throw new RuleViolationException("That profile address is taken.");
        }
        owner.setSlug(slug);
        return students.save(owner);
    }

    /* ---------------------------------------------------------- reports */

    @Transactional
    public void report(Account reporter, Long studentId, String reason) {
        Student subject = byId(studentId);

        if (reporter.getStudent() != null
                && reporter.getStudent().getId().equals(subject.getId())) {
            throw new RuleViolationException("You cannot report your own profile.");
        }
        if (reason == null || reason.isBlank()) {
            throw new RuleViolationException("Describe the problem.");
        }
        if (reports.existsBySubjectAndReporterAndState(
                subject, reporter, ProfileReport.State.OPEN)) {
            throw new RuleViolationException(
                    "You already have an open report about that profile.");
        }

        reports.save(new ProfileReport(subject, reporter, reason.trim()));
        audit.record(reporter.getEmail(), AuditService.REPORT_RAISED,
                "Report raised against " + subject.getEmail());
    }

    @Transactional(readOnly = true)
    public List<ProfileReport> openReports() {
        return reports.findByStateOrderByCreatedAtDesc(ProfileReport.State.OPEN);
    }

    @Transactional(readOnly = true)
    public long openReportCount() {
        return reports.countByState(ProfileReport.State.OPEN);
    }

    @Transactional
    public void resolveReport(Account actor, Long reportId,
                              ProfileReport.State outcome, String resolution) {
        if (outcome == ProfileReport.State.OPEN) {
            throw new RuleViolationException("Choose whether the report was actioned.");
        }
        ProfileReport report = reports.findById(reportId)
                .orElseThrow(() -> new NotFoundException("No report with id " + reportId));

        report.applyState(outcome);
        report.setResolution(resolution);
        reports.save(report);

        audit.record(actor.getEmail(), AuditService.REPORT_RESOLVED,
                "Report " + reportId + " " + outcome.getLabel().toLowerCase()
                + (resolution == null || resolution.isBlank() ? "" : " - " + resolution));
    }

    /* --------------------------------------------------------- helpers */

    /**
     * How complete a profile is, as a percentage, used by the dashboard. Only
     * counts things that make a profile useful to somebody reading it.
     */
    public int completeness(Student student) {
        int filled = 0;
        int total = 10;

        if (notBlank(student.getName())) filled++;
        if (notBlank(student.getCollege())) filled++;
        if (notBlank(student.getDepartment())) filled++;
        if (notBlank(student.getYearOfStudy())) filled++;
        if (notBlank(student.getBio())) filled++;
        if (notBlank(student.getInterests())) filled++;
        if (notBlank(student.getGithubUrl()) || notBlank(student.getLinkedinUrl())) filled++;
        if (!student.getSkills().isEmpty()) filled++;
        if (!student.getAchievements().isEmpty()) filled++;
        if (student.verifiedSkillCount() > 0) filled++;

        return (int) Math.round(100.0 * filled / total);
    }

    /** The next thing worth doing, shown next to the completeness meter. */
    public String completenessHint(Student student) {
        if (student.getSkills().isEmpty()) {
            return "Add your first skill.";
        }
        if (student.getSkills().stream().allMatch(s -> s.getEvidence().isEmpty())) {
            return "Attach evidence to a skill.";
        }
        if (student.verifiedSkillCount() == 0) {
            return "Send a skill for verification.";
        }
        if (student.getAchievements().isEmpty()) {
            return "Add a project or a certification.";
        }
        if (!notBlank(student.getBio())) {
            return "Write a short biography.";
        }
        if (!notBlank(student.getGithubUrl()) && !notBlank(student.getLinkedinUrl())) {
            return "Link your GitHub or LinkedIn profile.";
        }
        if (!notBlank(student.getDepartment())) {
            return "Add your department and year.";
        }
        return "Your profile is in good shape.";
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
