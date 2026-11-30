package com.skillproof.service;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import com.skillproof.domain.*;
import com.skillproof.repo.AccountRepository;
import com.skillproof.repo.EndorsementRepository;
import com.skillproof.repo.SkillRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Endorsements: one person saying they have seen another person use a skill.
 *
 * <p>An endorsement is intentionally the weakest signal on the platform. It
 * cannot change a verification status, it earns nothing at all on a skill that
 * has not been verified, and the engine caps the whole endorsement component at
 * a share of the points earned from reviewed work. What it does is add context
 * a reviewer and a recruiter can read.
 *
 * <p>Three defences against endorsement loops sit here rather than in the
 * engine, because the cheapest place to stop a bad write is before it happens:
 * nobody endorses themselves, nobody endorses the same skill twice, and a
 * suspended account cannot endorse at all.
 */
@Service
public class EndorsementService {

    private final EndorsementRepository endorsements;
    private final SkillRepository skills;
    private final AccountRepository accounts;
    private final NotificationService notifications;

    public EndorsementService(EndorsementRepository endorsements,
                              SkillRepository skills,
                              AccountRepository accounts,
                              NotificationService notifications) {
        this.endorsements = endorsements;
        this.skills = skills;
        this.accounts = accounts;
        this.notifications = notifications;
    }

    @Transactional
    public Endorsement endorse(Account endorser, Long skillId,
                               String relationship, String comment) {
        Skill skill = skills.findById(skillId)
                .orElseThrow(() -> new NotFoundException("No skill with id " + skillId));

        if (!endorser.isActive()) {
            throw new RuleViolationException("A suspended account cannot endorse.");
        }
        if (isSelf(endorser, skill.getStudent())) {
            throw new RuleViolationException("You cannot endorse your own skill.");
        }
        if (endorsements.existsBySkillAndEndorser(skill, endorser)) {
            throw new RuleViolationException(
                    "You have already endorsed that skill. One endorsement each.");
        }
        if (relationship == null || relationship.isBlank()) {
            throw new RuleViolationException("Say how you know this person.");
        }
        if (comment == null || comment.isBlank()) {
            throw new RuleViolationException(
                    "Add a short explanation of what you saw them do.");
        }
        if (comment.length() > 500) {
            throw new RuleViolationException("Keep the explanation under 500 characters.");
        }

        Endorsement endorsement = new Endorsement(
                skill, endorser, relationship.trim(), comment.trim());

        try {
            Endorsement saved = endorsements.save(endorsement);
            skill.getEndorsements().add(saved);

            notifications.notify(ownerAccountOf(skill),
                    endorser.resolveName() + " endorsed your " + skill.getName() + " skill",
                    "/endorsements", "neutral");
            return saved;
        } catch (DataIntegrityViolationException duplicate) {
            // The unique constraint is the real guard; this handles two
            // simultaneous submissions reaching the database together.
            throw new RuleViolationException("You have already endorsed that skill.");
        }
    }

    @Transactional(readOnly = true)
    public List<Endorsement> receivedBy(Student student) {
        return endorsements.findForStudent(student);
    }

    @Transactional(readOnly = true)
    public List<Endorsement> givenBy(Account account) {
        return endorsements.findByEndorserOrderByCreatedAtDesc(account);
    }

    /** Whether this viewer is allowed to endorse this skill, for the interface. */
    @Transactional(readOnly = true)
    public boolean mayEndorse(Account viewer, Skill skill) {
        if (viewer == null || !viewer.isActive()) {
            return false;
        }
        if (isSelf(viewer, skill.getStudent())) {
            return false;
        }
        return !endorsements.existsBySkillAndEndorser(skill, viewer);
    }

    private boolean isSelf(Account account, Student student) {
        if (account.getStudent() != null
                && account.getStudent().getId() != null
                && account.getStudent().getId().equals(student.getId())) {
            return true;
        }
        return account.getEmail() != null
                && account.getEmail().equalsIgnoreCase(student.getEmail());
    }

    /**
     * The login account behind a portfolio. A seeded demonstration portfolio
     * can exist without one, so this may be null, and the notification service
     * ignores a null recipient rather than failing the endorsement.
     */
    private Account ownerAccountOf(Skill skill) {
        String email = skill.getStudent().getEmail();
        if (email == null) {
            return null;
        }
        return accounts.findByEmailIgnoreCase(email).orElse(null);
    }
}
