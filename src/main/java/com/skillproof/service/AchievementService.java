package com.skillproof.service;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import com.skillproof.domain.*;
import com.skillproof.repo.AchievementRepository;
import com.skillproof.repo.VerificationRequestRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/** Projects, certifications, internships and competition results. */
@Service
public class AchievementService {

    private final AchievementRepository achievements;
    private final VerificationRequestRepository requests;

    public AchievementService(AchievementRepository achievements,
                              VerificationRequestRepository requests) {
        this.achievements = achievements;
        this.requests = requests;
    }

    /** The fields a student fills in, bound from the form. */
    public record Submission(
            AchievementType type,
            String title,
            String organisation,
            String roleOrPosition,
            String description,
            String technologies,
            String repositoryUrl,
            String demoUrl,
            String imageUrl,
            LocalDate startDate,
            LocalDate endDate,
            boolean teamEffort,
            String contribution) {
    }

    @Transactional(readOnly = true)
    public List<Achievement> of(Student student) {
        return achievements.findByStudentOrderByEndDateDesc(student);
    }

    @Transactional(readOnly = true)
    public List<Achievement> of(Student student, AchievementType type) {
        return achievements.findByStudentAndTypeOrderByEndDateDesc(student, type);
    }

    @Transactional(readOnly = true)
    public Achievement owned(Student owner, Long id) {
        Achievement achievement = achievements.findById(id)
                .orElseThrow(() -> new NotFoundException("No portfolio item with id " + id));
        if (!achievement.getStudent().getId().equals(owner.getId())) {
            throw new AccessDeniedException("That item belongs to another student.");
        }
        return achievement;
    }

    @Transactional
    public Achievement add(Student owner, Submission form) {
        validate(form);

        if (achievements.existsByStudentAndTypeAndTitleIgnoreCase(
                owner, form.type(), form.title().trim())) {
            throw new RuleViolationException(
                    "You already have a " + form.type().getLabel().toLowerCase()
                    + " with that title. The same item cannot be filed twice.");
        }

        Achievement achievement = new Achievement(owner, form.type(), form.title().trim());
        apply(achievement, form);
        Achievement saved = achievements.save(achievement);
        owner.getAchievements().add(saved);
        return saved;
    }

    /**
     * Edits an item that is not under review and not already verified. A
     * verified item is frozen, because its content is what a reviewer approved.
     */
    @Transactional
    public Achievement update(Student owner, Long id, Submission form) {
        Achievement achievement = owned(owner, id);

        if (achievement.getStatus() == VerificationStatus.PENDING) {
            throw new RuleViolationException(
                    "That item is being reviewed. Wait for the decision before editing it.");
        }
        if (achievement.getStatus() == VerificationStatus.VERIFIED) {
            throw new RuleViolationException(
                    "A verified item cannot be edited, because its details are what the "
                    + "reviewer approved.");
        }

        validate(form);
        achievement.setType(form.type());
        achievement.setTitle(form.title().trim());
        apply(achievement, form);
        return achievements.save(achievement);
    }

    /** Removes an item that has never been reviewed. */
    @Transactional
    public void remove(Student owner, Long id) {
        Achievement achievement = owned(owner, id);

        boolean reviewed = requests.findByStudentOrderBySubmittedAtDesc(owner).stream()
                .anyMatch(r -> r.getSubjectType() == SubjectType.ACHIEVEMENT
                        && r.getAchievement() != null
                        && r.getAchievement().getId().equals(achievement.getId()));

        if (reviewed) {
            throw new RuleViolationException(
                    "That item has a verification record, so it cannot be deleted. "
                    + "Verification history is kept on purpose.");
        }
        if (!achievement.getCitedBy().isEmpty()) {
            throw new RuleViolationException(
                    "Evidence on your skills cites that item. Detach the evidence first.");
        }
        achievements.delete(achievement);
    }

    /* --------------------------------------------------------- helpers */

    private void validate(Submission form) {
        if (form.type() == null) {
            throw new RuleViolationException("Choose what kind of item this is.");
        }
        if (form.title() == null || form.title().isBlank()) {
            throw new RuleViolationException("Give this a title.");
        }
        if (form.endDate() == null) {
            throw new RuleViolationException("Enter the date this finished.");
        }
        if (form.endDate().isAfter(LocalDate.now())) {
            throw new RuleViolationException("The end date cannot be in the future.");
        }
        if (form.startDate() != null && form.startDate().isAfter(form.endDate())) {
            throw new RuleViolationException("The start date cannot be after the end date.");
        }
        if (form.type() == AchievementType.CERTIFICATION
                && (form.organisation() == null || form.organisation().isBlank())) {
            throw new RuleViolationException("Name the organisation that issued the certificate.");
        }
        if (form.type() == AchievementType.INTERNSHIP
                && (form.organisation() == null || form.organisation().isBlank())) {
            throw new RuleViolationException("Name the organisation you interned with.");
        }
    }

    private void apply(Achievement achievement, Submission form) {
        achievement.setOrganisation(trim(form.organisation()));
        achievement.setRoleOrPosition(trim(form.roleOrPosition()));
        achievement.setDescription(trim(form.description()));
        achievement.setTechnologies(trim(form.technologies()));
        achievement.setRepositoryUrl(EvidenceService.normaliseUrl(form.repositoryUrl()));
        achievement.setDemoUrl(EvidenceService.normaliseUrl(form.demoUrl()));
        achievement.setImageUrl(EvidenceService.normaliseUrl(form.imageUrl()));
        achievement.setStartDate(form.startDate());
        achievement.setEndDate(form.endDate());
        achievement.setTeamEffort(form.teamEffort());
        achievement.setContribution(trim(form.contribution()));
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
