package com.skillproof.service;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import com.skillproof.domain.*;
import com.skillproof.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The verification workflow, and the only place in the application where a
 * verification status is ever written.
 *
 * <p>Nothing else can set a status. The entities expose no setStatus method, so
 * no request parameter can bind to one, and no controller holds a reference
 * that would let it try. The complete path from a claim to a verified claim
 * runs through {@link #decide}, which checks four things before it writes
 * anything:
 *
 * <ol>
 *   <li>the request is still open, so one decision cannot be applied twice;</li>
 *   <li>the reviewer holds a scope covering the category, so authority is
 *       explicit rather than implied by the role;</li>
 *   <li>the reviewer is not the owner of the work, which is what makes
 *       self-verification impossible even for a verifier who is also a
 *       student;</li>
 *   <li>an approval actually rests on evidence a reviewer accepted as
 *       proof.</li>
 * </ol>
 *
 * <p>Every decision appends an immutable {@link VerificationDecision}, so the
 * history shows who decided what, when, and why.
 */
@Service
public class VerificationService {

    private final VerificationRequestRepository requests;
    private final VerificationDecisionRepository decisions;
    private final SkillRepository skills;
    private final AchievementRepository achievements;
    private final EvidenceRepository evidence;
    private final AccountRepository accounts;
    private final AccountService accountService;
    private final NotificationService notifications;
    private final AuditService audit;
    private final ScoringService scoring;

    public VerificationService(VerificationRequestRepository requests,
                               VerificationDecisionRepository decisions,
                               SkillRepository skills,
                               AchievementRepository achievements,
                               EvidenceRepository evidence,
                               AccountRepository accounts,
                               AccountService accountService,
                               NotificationService notifications,
                               AuditService audit,
                               ScoringService scoring) {
        this.requests = requests;
        this.decisions = decisions;
        this.skills = skills;
        this.achievements = achievements;
        this.evidence = evidence;
        this.accounts = accounts;
        this.accountService = accountService;
        this.notifications = notifications;
        this.audit = audit;
        this.scoring = scoring;
    }

    /* ------------------------------------------------------- submission */

    /**
     * Opens a review request for a skill. The owner is passed in by the
     * controller from the authenticated principal, never from the form, and is
     * checked against the record.
     */
    @Transactional
    public VerificationRequest submitSkill(Student owner, Long skillId, String note) {
        Skill skill = skills.findById(skillId)
                .orElseThrow(() -> new NotFoundException("No skill with id " + skillId));
        requireOwnership(owner, skill.getStudent());

        if (skill.getEvidence().isEmpty()) {
            throw new RuleViolationException(
                    "Attach at least one piece of evidence before asking for verification.");
        }
        if (skill.getStatus() == VerificationStatus.PENDING) {
            throw new RuleViolationException("That skill is already waiting for review.");
        }
        if (skill.getStatus() == VerificationStatus.VERIFIED) {
            throw new RuleViolationException("That skill is already verified.");
        }
        if (requests.findFirstBySkillAndStatus(skill, VerificationStatus.PENDING).isPresent()) {
            throw new RuleViolationException("A review of that skill is already open.");
        }

        VerificationRequest request = requests.save(VerificationRequest.forSkill(skill, note));
        skill.applyStatus(VerificationStatus.PENDING);
        skills.save(skill);

        audit.record(owner.getEmail(), AuditService.VERIFICATION_SUBMITTED,
                "Skill " + skill.getName() + " submitted under " + skill.getCategory().getLabel());
        notifyReviewers(request);
        return request;
    }

    /** Opens a review request for a portfolio item. */
    @Transactional
    public VerificationRequest submitAchievement(Student owner,
                                                 Long achievementId,
                                                 SkillCategory category,
                                                 String note) {
        Achievement achievement = achievements.findById(achievementId)
                .orElseThrow(() -> new NotFoundException("No achievement with id " + achievementId));
        requireOwnership(owner, achievement.getStudent());

        if (category == null) {
            throw new RuleViolationException(
                    "Choose the category a reviewer should assess this under.");
        }
        if (achievement.getStatus() == VerificationStatus.PENDING) {
            throw new RuleViolationException("That item is already waiting for review.");
        }
        if (achievement.getStatus() == VerificationStatus.VERIFIED) {
            throw new RuleViolationException("That item is already verified.");
        }
        if (requests.findFirstByAchievementAndStatus(achievement, VerificationStatus.PENDING)
                .isPresent()) {
            throw new RuleViolationException("A review of that item is already open.");
        }
        boolean hasSomethingToCheck = achievement.getRepositoryUrl() != null
                || achievement.getDemoUrl() != null
                || !achievement.getCitedBy().isEmpty();
        if (!hasSomethingToCheck) {
            throw new RuleViolationException(
                    "Add a link, or attach this item to a piece of evidence, "
                    + "so a reviewer has something to check.");
        }

        VerificationRequest request = requests.save(
                VerificationRequest.forAchievement(achievement, category, note));
        achievement.applyStatus(VerificationStatus.PENDING);
        achievements.save(achievement);

        audit.record(owner.getEmail(), AuditService.VERIFICATION_SUBMITTED,
                achievement.getType().getLabel() + " " + achievement.getTitle() + " submitted");
        notifyReviewers(request);
        return request;
    }

    /* ---------------------------------------------------------- review */

    /**
     * Applies a reviewer decision.
     *
     * @param reviewer     the signed-in reviewer, from the principal
     * @param requestId    the request being decided
     * @param decision     approve, reject, or ask for more information
     * @param reason       required for a rejection or an information request
     * @param evidenceTiers tier chosen per evidence id, for a skill approval
     */
    @Transactional
    public VerificationRequest decide(Account reviewer,
                                      Long requestId,
                                      ReviewDecision decision,
                                      String reason,
                                      Map<Long, EvidenceTier> evidenceTiers) {

        VerificationRequest request = requests.findById(requestId)
                .orElseThrow(() -> new NotFoundException("No request with id " + requestId));

        // 1. The request has to still be open.
        if (!request.isOpen()) {
            throw new RuleViolationException("That review has already been closed.");
        }

        // 2. Reviewing has to be within the authority this reviewer was given.
        if (!reviewer.canReview()) {
            throw new RuleViolationException("Your account cannot review submissions.");
        }
        if (!accountService.scopesOf(reviewer).contains(request.getCategory())) {
            throw new RuleViolationException(
                    "You are not assigned to review " + request.getCategory().getLabel() + ".");
        }

        // 3. Nobody reviews their own work, whatever role they hold.
        if (isOwnWork(reviewer, request)) {
            throw new RuleViolationException("You cannot review your own submission.");
        }

        // 4. A rejection or an information request has to say why.
        if (decision.requiresReason() && (reason == null || reason.isBlank())) {
            throw new RuleViolationException("Give the student a reason.");
        }

        EvidenceTier granted = switch (decision) {
            case APPROVED -> approve(request, evidenceTiers);
            case REJECTED -> {
                applySubjectStatus(request, VerificationStatus.REJECTED);
                yield null;
            }
            case MORE_INFO -> {
                // Returned to the student so it can be strengthened and resubmitted.
                applySubjectStatus(request, VerificationStatus.UNVERIFIED);
                yield null;
            }
        };

        request.applyStatus(decision == ReviewDecision.APPROVED
                ? VerificationStatus.VERIFIED
                : VerificationStatus.REJECTED);
        request.setClosedAt(Instant.now());
        request.setClosedBy(reviewer);

        VerificationDecision record = new VerificationDecision(
                request, reviewer, decision, reason, granted);
        request.getDecisions().add(record);
        decisions.save(record);
        requests.save(request);

        audit.record(reviewer.getEmail(), AuditService.VERIFICATION_DECIDED,
                decision.name() + " on " + request.getSubjectType() + " "
                + request.subjectTitle() + " of " + request.getStudent().getEmail()
                + (granted == null ? "" : " at tier " + granted));

        notifyStudent(request, decision, reason);

        // Reputation is recomputed from the database on read, so there is no
        // stored score to drift. The snapshot only feeds the growth chart.
        scoring.snapshot(request.getStudent());

        return request;
    }

    /**
     * Applies an approval. For a skill, the reviewer assigns a tier to each
     * piece of evidence and at least one has to reach a verified tier, so an
     * approval always rests on something the reviewer actually accepted as
     * proof rather than on the click alone.
     */
    private EvidenceTier approve(VerificationRequest request, Map<Long, EvidenceTier> tiers) {
        if (request.getSubjectType() == SubjectType.ACHIEVEMENT) {
            applySubjectStatus(request, VerificationStatus.VERIFIED);
            return EvidenceTier.ISSUER;
        }

        Skill skill = request.getSkill();
        Map<Long, EvidenceTier> chosen = tiers == null ? Map.of() : tiers;
        EvidenceTier best = null;

        for (Evidence item : skill.getEvidence()) {
            EvidenceTier tier = chosen.get(item.getId());
            if (tier == null) {
                continue;
            }
            item.applyTier(tier);
            evidence.save(item);
            if (tier.isVerified() && (best == null || tier.getWeight() > best.getWeight())) {
                best = tier;
            }
        }

        if (best == null) {
            throw new RuleViolationException(
                    "To approve a skill, grade at least one piece of evidence as "
                    + EvidenceTier.ISSUER.getLabel() + " or "
                    + EvidenceTier.AUTO.getLabel() + ".");
        }

        applySubjectStatus(request, VerificationStatus.VERIFIED);
        return best;
    }

    /** The single point at which a subject status changes. */
    private void applySubjectStatus(VerificationRequest request, VerificationStatus status) {
        if (request.getSubjectType() == SubjectType.SKILL) {
            Skill skill = request.getSkill();
            skill.applyStatus(status);
            skills.save(skill);
        } else {
            Achievement achievement = request.getAchievement();
            achievement.applyStatus(status);
            achievements.save(achievement);
        }
    }

    /* ----------------------------------------------------------- queues */

    /** Open requests this reviewer is permitted to act on. */
    @Transactional(readOnly = true)
    public List<VerificationRequest> queueFor(Account reviewer) {
        Collection<SkillCategory> scopes = accountService.scopesOf(reviewer);
        if (scopes.isEmpty()) {
            return List.of();
        }
        return requests.openInScope(scopes).stream()
                .filter(r -> !isOwnWork(reviewer, r))
                .toList();
    }

    @Transactional(readOnly = true)
    public long queueSizeFor(Account reviewer) {
        Collection<SkillCategory> scopes = accountService.scopesOf(reviewer);
        return scopes.isEmpty() ? 0 : requests.countOpenInScope(scopes);
    }

    /**
     * Loads a request for review, refusing it unless this reviewer is actually
     * allowed to see it. Access control on the detail page matters as much as
     * on the action, because the page shows private evidence.
     */
    @Transactional(readOnly = true)
    public VerificationRequest forReview(Account reviewer, Long requestId) {
        VerificationRequest request = requests.findById(requestId)
                .orElseThrow(() -> new NotFoundException("No request with id " + requestId));

        if (!reviewer.canReview()) {
            throw new RuleViolationException("Your account cannot review submissions.");
        }
        if (!accountService.scopesOf(reviewer).contains(request.getCategory())) {
            throw new RuleViolationException(
                    "That submission is outside your review scope.");
        }
        if (isOwnWork(reviewer, request)) {
            throw new RuleViolationException("You cannot review your own submission.");
        }
        return request;
    }

    @Transactional(readOnly = true)
    public List<VerificationDecision> historyFor(Account reviewer) {
        return decisions.findByReviewerOrderByDecidedAtDesc(reviewer);
    }

    @Transactional(readOnly = true)
    public long decisionCountFor(Account reviewer) {
        return decisions.countByReviewer(reviewer);
    }

    @Transactional(readOnly = true)
    public List<VerificationRequest> requestsOf(Student student) {
        return requests.findByStudentOrderBySubmittedAtDesc(student);
    }

    @Transactional(readOnly = true)
    public List<VerificationRequest> allOpen() {
        return requests.findByStatusOrderBySubmittedAtAsc(VerificationStatus.PENDING);
    }

    @Transactional(readOnly = true)
    public List<VerificationDecision> recentDecisions() {
        return decisions.findTop30ByOrderByDecidedAtDesc();
    }

    /* ---------------------------------------------------------- guards */

    /**
     * True when the reviewer and the student under review are the same person.
     * Checked both by portfolio identity and by email, so linking a verifier
     * account to a portfolio later cannot open a gap.
     */
    private boolean isOwnWork(Account reviewer, VerificationRequest request) {
        Student subject = request.getStudent();
        if (reviewer.getStudent() != null
                && reviewer.getStudent().getId() != null
                && reviewer.getStudent().getId().equals(subject.getId())) {
            return true;
        }
        return reviewer.getEmail() != null
                && reviewer.getEmail().equalsIgnoreCase(subject.getEmail());
    }

    private void requireOwnership(Student owner, Student recordOwner) {
        if (owner == null || recordOwner == null
                || !owner.getId().equals(recordOwner.getId())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "That record belongs to another student.");
        }
    }

    /* --------------------------------------------------- notifications */

    private void notifyReviewers(VerificationRequest request) {
        for (Account account : accounts.findByRoleOrderByCreatedAtDesc(Role.VERIFIER)) {
            if (accountService.scopesOf(account).contains(request.getCategory())
                    && !isOwnWork(account, request)) {
                notifications.notify(account,
                        request.getStudent().getName() + " submitted "
                        + request.subjectTitle() + " for review",
                        "/verify/" + request.getId(), "pending");
            }
        }
    }

    private void notifyStudent(VerificationRequest request, ReviewDecision decision, String reason) {
        accounts.findByEmailIgnoreCase(request.getStudent().getEmail()).ifPresent(account -> {
            String message = switch (decision) {
                case APPROVED -> request.subjectTitle() + " was verified";
                case REJECTED -> request.subjectTitle() + " was rejected: " + reason;
                case MORE_INFO -> request.subjectTitle()
                        + " needs more information: " + reason;
            };
            notifications.notify(account, message, "/verification", decision.getTone());
        });
    }
}
