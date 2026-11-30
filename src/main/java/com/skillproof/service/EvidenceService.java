package com.skillproof.service;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import com.skillproof.domain.*;
import com.skillproof.repo.AchievementRepository;
import com.skillproof.repo.EvidenceRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Attaching proof to a skill claim.
 *
 * <p>The rule that matters most is in {@link #add}: new evidence always enters
 * at the self-reported tier, whatever it is and however it arrived. Uploading a
 * certificate or pasting a repository link moves nothing by itself. Only a
 * reviewer, through {@link VerificationService}, can grade evidence up to a
 * tier that carries real weight. That is the difference between this platform
 * and a resume.
 */
@Service
public class EvidenceService {

    private final EvidenceRepository evidence;
    private final AchievementRepository achievements;
    private final SkillService skillService;
    private final StorageService storage;

    public EvidenceService(EvidenceRepository evidence,
                           AchievementRepository achievements,
                           SkillService skillService,
                           StorageService storage) {
        this.evidence = evidence;
        this.achievements = achievements;
        this.skillService = skillService;
        this.storage = storage;
    }

    /** The fields a student fills in. A plain carrier, bound from the form. */
    public record Submission(
            Long skillId,
            String title,
            EvidenceKind kind,
            String description,
            String url,
            Integer complexity,
            LocalDate completedOn,
            Long achievementId) {
    }

    @Transactional(readOnly = true)
    public List<Evidence> of(Student student) {
        return evidence.findByStudentOrderByCreatedAtDesc(student);
    }

    @Transactional(readOnly = true)
    public Evidence owned(Student owner, Long evidenceId) {
        Evidence item = evidence.findById(evidenceId)
                .orElseThrow(() -> new NotFoundException("No evidence with id " + evidenceId));
        if (!item.getStudent().getId().equals(owner.getId())) {
            throw new AccessDeniedException("That evidence belongs to another student.");
        }
        return item;
    }

    /**
     * Files a new piece of evidence against a skill.
     *
     * @param file an optional upload; evidence may be a link on its own
     */
    @Transactional
    public Evidence add(Student owner, Submission form, MultipartFile file) {
        Skill skill = skillService.owned(owner, form.skillId());

        if (skill.getStatus() == VerificationStatus.PENDING) {
            throw new RuleViolationException(
                    "That skill is being reviewed. Adding evidence now would change what "
                    + "the reviewer is looking at. Wait for the decision.");
        }
        if (form.title() == null || form.title().isBlank()) {
            throw new RuleViolationException("Give the evidence a title.");
        }
        if (form.kind() == null) {
            throw new RuleViolationException("Say what kind of evidence this is.");
        }

        String url = normaliseUrl(form.url());
        boolean hasUpload = file != null && !file.isEmpty();
        if (url == null && !hasUpload) {
            throw new RuleViolationException(
                    "Add a link, upload a document, or both. Evidence needs something to check.");
        }
        if (url != null && evidence.existsBySkillAndUrlIgnoreCase(skill, url)) {
            throw new RuleViolationException(
                    "That link is already filed under this skill. "
                    + "The same proof cannot be counted twice.");
        }

        LocalDate completedOn = form.completedOn() == null ? LocalDate.now() : form.completedOn();
        if (completedOn.isAfter(LocalDate.now())) {
            throw new RuleViolationException("Evidence cannot be completed in the future.");
        }

        Evidence item = new Evidence(skill, form.title().trim(), form.kind());
        item.setStudent(owner);
        item.setDescription(form.description());
        item.setUrl(url);
        item.setComplexity(form.complexity() == null ? 1 : form.complexity());
        item.setCompletedOn(completedOn);

        if (form.achievementId() != null) {
            Achievement achievement = achievements.findById(form.achievementId())
                    .orElseThrow(() -> new NotFoundException("No achievement with that id"));
            if (!achievement.getStudent().getId().equals(owner.getId())) {
                throw new AccessDeniedException("That portfolio item belongs to another student.");
            }
            item.setAchievement(achievement);
        }

        StorageService.Stored stored = storage.store(file);
        if (stored != null) {
            item.setStoredFile(stored.storedName());
            item.setOriginalFilename(stored.originalName());
            item.setContentType(stored.contentType());
            item.setFileSize(stored.size());
        }

        // Explicit, and the reason this platform means anything: proof starts
        // unproven. Only a reviewer can raise the tier.
        item.applyTier(EvidenceTier.SELF);

        Evidence saved = evidence.save(item);
        skill.getEvidence().add(saved);

        // A rejected skill with new evidence becomes submittable again.
        if (skill.getStatus() == VerificationStatus.REJECTED) {
            skill.applyStatus(VerificationStatus.UNVERIFIED);
        }
        return saved;
    }

    /**
     * Removes a piece of evidence. Evidence a reviewer graded as proof stays,
     * because deleting it would leave a verified skill standing on nothing.
     */
    @Transactional
    public void remove(Student owner, Long evidenceId) {
        Evidence item = owned(owner, evidenceId);

        if (item.getSkill().getStatus() == VerificationStatus.PENDING) {
            throw new RuleViolationException(
                    "That skill is being reviewed. You cannot withdraw its evidence now.");
        }
        if (item.isVerified()) {
            throw new RuleViolationException(
                    "A reviewer accepted that document as proof, so it stays on the record. "
                    + "Verified evidence cannot be removed.");
        }

        String storedFile = item.getStoredFile();
        item.getSkill().getEvidence().remove(item);
        evidence.delete(item);
        storage.delete(storedFile);
    }

    /**
     * Decides whether an account may download a stored evidence file. The owner
     * may always see their own. A reviewer or administrator may see it because
     * they have to in order to review it. Nobody else may, which is why public
     * profiles show that evidence exists without exposing the document.
     */
    @Transactional(readOnly = true)
    public boolean mayDownload(Account viewer, Evidence item) {
        if (viewer == null) {
            return false;
        }
        if (viewer.canReview()) {
            return true;
        }
        return viewer.getStudent() != null
                && viewer.getStudent().getId().equals(item.getStudent().getId());
    }

    @Transactional(readOnly = true)
    public Evidence byId(Long evidenceId) {
        return evidence.findById(evidenceId)
                .orElseThrow(() -> new NotFoundException("No evidence with id " + evidenceId));
    }

    /**
     * Accepts only http and https links. Anything else, in particular
     * javascript: and data: forms, is rejected rather than cleaned up, because
     * a link on a public profile page is a link other people will click.
     */
    static String normaliseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new RuleViolationException(
                    "Links have to start with http:// or https://");
        }
        if (trimmed.length() > 600) {
            throw new RuleViolationException("That link is too long.");
        }
        return trimmed;
    }
}
