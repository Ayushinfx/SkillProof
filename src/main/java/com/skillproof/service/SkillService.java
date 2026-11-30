package com.skillproof.service;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import com.skillproof.domain.*;
import com.skillproof.repo.SkillRepository;
import com.skillproof.repo.VerificationRequestRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Adding, editing and removing skill claims.
 *
 * <p>Three rules here exist to stop the verification record being quietly
 * undermined after the fact. A verified or pending skill cannot have its level
 * or category edited, because both change what was reviewed and what it is
 * worth. A skill that has ever been through review cannot be deleted, because
 * that would erase a decision somebody made and signed. And a skill name is
 * unique per student, so the same claim cannot be filed twice to collect the
 * points twice.
 */
@Service
public class SkillService {

    private final SkillRepository skills;
    private final VerificationRequestRepository requests;

    public SkillService(SkillRepository skills, VerificationRequestRepository requests) {
        this.skills = skills;
        this.requests = requests;
    }

    @Transactional(readOnly = true)
    public List<Skill> of(Student student) {
        return skills.findByStudentOrderByNameAsc(student);
    }

    @Transactional(readOnly = true)
    public Skill owned(Student owner, Long skillId) {
        Skill skill = skills.findById(skillId)
                .orElseThrow(() -> new NotFoundException("No skill with id " + skillId));
        if (!skill.getStudent().getId().equals(owner.getId())) {
            throw new AccessDeniedException("That skill belongs to another student.");
        }
        return skill;
    }

    @Transactional
    public Skill add(Student owner, String name, SkillCategory category, SkillLevel level) {
        String clean = name == null ? "" : name.trim();
        if (clean.isBlank()) {
            throw new RuleViolationException("Name the skill.");
        }
        if (clean.length() > 80) {
            throw new RuleViolationException("Use a shorter skill name.");
        }
        if (category == null || level == null) {
            throw new RuleViolationException("Choose a category and a level.");
        }
        if (skills.existsByStudentAndNormalisedName(owner, clean.toLowerCase())) {
            throw new RuleViolationException(
                    clean + " is already on your profile. Add evidence to it instead.");
        }
        Skill saved = skills.save(new Skill(owner, clean, category, level));

        // Keep the in-memory profile consistent with what was just written, so
        // a reputation calculation later in the same request sees the new skill.
        owner.getSkills().add(saved);
        return saved;
    }

    /**
     * Updates the category and level of a skill that has not been reviewed.
     * Changing either of these on a verified skill would change what the
     * reviewer agreed to and what the claim is worth, so it is refused; the
     * student deletes nothing and simply adds the stronger claim separately.
     */
    @Transactional
    public Skill update(Student owner, Long skillId, SkillCategory category, SkillLevel level) {
        Skill skill = owned(owner, skillId);

        if (skill.getStatus() == VerificationStatus.PENDING) {
            throw new RuleViolationException(
                    "That skill is being reviewed. Wait for the decision before editing it.");
        }
        if (skill.getStatus() == VerificationStatus.VERIFIED) {
            throw new RuleViolationException(
                    "A verified skill cannot be re-levelled, because that would change "
                    + "what the reviewer approved.");
        }
        if (category != null) {
            skill.setCategory(category);
        }
        if (level != null) {
            skill.setLevel(level);
        }
        return skills.save(skill);
    }

    /**
     * Removes a skill that has never been reviewed. Once a decision exists the
     * skill stays, so the verification history remains complete.
     */
    @Transactional
    public void remove(Student owner, Long skillId) {
        Skill skill = owned(owner, skillId);

        boolean reviewed = !requests.findByStudentOrderBySubmittedAtDesc(owner).stream()
                .filter(r -> r.getSubjectType() == SubjectType.SKILL)
                .filter(r -> r.getSkill() != null)
                .filter(r -> r.getSkill().getId().equals(skill.getId()))
                .toList()
                .isEmpty();

        if (reviewed) {
            throw new RuleViolationException(
                    "That skill has a verification record, so it cannot be deleted. "
                    + "Verification history is kept on purpose.");
        }
        skills.delete(skill);
    }
}
