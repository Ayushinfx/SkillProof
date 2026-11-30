package com.skillproof;

import com.skillproof.domain.*;
import com.skillproof.repo.*;
import com.skillproof.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The verification workflow end to end: submission, review, the three possible
 * outcomes, and what each one does to reputation.
 *
 * <p>These tests exercise the real services against a real database, because
 * the properties worth proving here are about state transitions and
 * persistence, not arithmetic.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class VerificationWorkflowTest {

    @Autowired AccountRepository accounts;
    @Autowired SkillRepository skills;
    @Autowired AchievementRepository achievements;
    @Autowired VerificationRequestRepository requests;
    @Autowired VerificationDecisionRepository decisions;
    @Autowired AuditLogRepository auditLog;
    @Autowired PasswordEncoder passwords;

    @Autowired AccountService accountService;
    @Autowired SkillService skillService;
    @Autowired EvidenceService evidenceService;
    @Autowired AchievementService achievementService;
    @Autowired VerificationService verification;
    @Autowired ScoringService scoring;
    @Autowired NotificationService notifications;

    private Account student;
    private Account reviewer;
    private Account admin;
    private Skill skill;
    private Evidence evidence;

    @BeforeEach
    void setUp() {
        student = accountService.register("Student One", "College A",
                "student@example.com", "password123");

        admin = accounts.save(new Account("admin@example.com",
                passwords.encode("password123"), Role.ADMIN, null));
        reviewer = accounts.save(new Account("reviewer@example.com",
                passwords.encode("password123"), Role.VERIFIER, null));
        accountService.grantScope(admin, reviewer.getId(),
                SkillCategory.PROGRAMMING_LANGUAGES);

        skill = skillService.add(student.getStudent(), "Java",
                SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.ADVANCED);
        evidence = evidenceService.add(student.getStudent(),
                new EvidenceService.Submission(skill.getId(), "A real project",
                        EvidenceKind.PROJECT, "Built and shipped it.",
                        "https://example.com/repo", 4,
                        LocalDate.now().minusMonths(2), null), null);
    }

    /* ----------------------------------------------------- the happy path */

    @Test
    @DisplayName("A full approval moves the skill to verified and awards points")
    void approvalVerifiesAndAwards() {
        assertThat(scoring.reputationOf(student.getStudent()).total()).isZero();

        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        assertThat(request.getStatus()).isEqualTo(VerificationStatus.PENDING);
        assertThat(skills.findById(skill.getId()).orElseThrow().getStatus())
                .isEqualTo(VerificationStatus.PENDING);
        // Pending is still worth nothing.
        assertThat(scoring.reputationOf(student.getStudent()).total()).isZero();

        verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                "Checked the repository, the commits are theirs.",
                Map.of(evidence.getId(), EvidenceTier.AUTO));

        Skill verified = skills.findById(skill.getId()).orElseThrow();
        assertThat(verified.getStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(verified.getEvidence().get(0).getTier()).isEqualTo(EvidenceTier.AUTO);

        ScoringService.Reputation reputation = scoring.reputationOf(student.getStudent());
        assertThat(reputation.total()).isGreaterThan(0);
        assertThat(reputation.verifiedSkills()).isEqualTo(1);
    }

    /**
     * The guard that stops an approval being a rubber stamp: a reviewer has to
     * actually accept a document as proof.
     */
    @Test
    @DisplayName("An approval is refused unless some evidence reaches a verified tier")
    void approvalNeedsRealProof() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        // Grading everything as merely endorsed is not proof.
        assertThatThrownBy(() -> verification.decide(
                reviewer, request.getId(), ReviewDecision.APPROVED, "Fine",
                Map.of(evidence.getId(), EvidenceTier.ENDORSED)))
                .hasMessageContaining("grade at least one piece of evidence");

        assertThat(skills.findById(skill.getId()).orElseThrow().getStatus())
                .isEqualTo(VerificationStatus.PENDING);
    }

    @Test
    @DisplayName("An approval with no tiers chosen at all is refused")
    void approvalWithNoGradingIsRefused() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        assertThatThrownBy(() -> verification.decide(
                reviewer, request.getId(), ReviewDecision.APPROVED, "Fine", Map.of()))
                .hasMessageContaining("grade at least one piece of evidence");
    }

    /* ------------------------------------------------------- rejection */

    @Test
    @DisplayName("A rejection leaves the claim at zero and records the reason")
    void rejectionRecordsAReason() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        verification.decide(reviewer, request.getId(), ReviewDecision.REJECTED,
                "The repository does not show your own commits.", Map.of());

        assertThat(skills.findById(skill.getId()).orElseThrow().getStatus())
                .isEqualTo(VerificationStatus.REJECTED);
        assertThat(scoring.reputationOf(student.getStudent()).total()).isZero();

        VerificationDecision recorded = requests.findById(request.getId())
                .orElseThrow().getDecisions().get(0);

        assertThat(recorded.getDecision()).isEqualTo(ReviewDecision.REJECTED);
        assertThat(recorded.getReason()).contains("own commits");
        assertThat(recorded.getReviewerName()).isNotBlank();
        assertThat(recorded.getDecidedAt()).isNotNull();
    }

    @Test
    @DisplayName("A rejection without a reason is refused")
    void rejectionNeedsAReason() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        assertThatThrownBy(() -> verification.decide(
                reviewer, request.getId(), ReviewDecision.REJECTED, "   ", Map.of()))
                .hasMessageContaining("Give the student a reason");
    }

    @Test
    @DisplayName("Adding evidence to a rejected skill makes it submittable again")
    void rejectedWorkCanBeStrengthenedAndResubmitted() {
        VerificationRequest first = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");
        verification.decide(reviewer, first.getId(), ReviewDecision.REJECTED,
                "Not enough to go on.", Map.of());

        assertThat(skills.findById(skill.getId()).orElseThrow().getStatus())
                .isEqualTo(VerificationStatus.REJECTED);

        evidenceService.add(student.getStudent(), new EvidenceService.Submission(
                skill.getId(), "A stronger project", EvidenceKind.PROJECT,
                "This one is clearly mine.", "https://example.com/better",
                5, LocalDate.now(), null), null);

        Skill reopened = skills.findById(skill.getId()).orElseThrow();
        assertThat(reopened.getStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(reopened.isReadyToSubmit()).isTrue();

        VerificationRequest second = verification.submitSkill(
                student.getStudent(), skill.getId(), "Resubmitting");
        assertThat(second.getId()).isNotEqualTo(first.getId());
    }

    /* --------------------------------------------------- more information */

    @Test
    @DisplayName("An information request returns the claim so it can be resubmitted")
    void moreInfoReturnsTheClaim() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        verification.decide(reviewer, request.getId(), ReviewDecision.MORE_INFO,
                "Tell me which parts you wrote.", Map.of());

        Skill returned = skills.findById(skill.getId()).orElseThrow();

        assertThat(returned.getStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(returned.isReadyToSubmit()).isTrue();
        assertThat(scoring.reputationOf(student.getStudent()).total()).isZero();

        // The history still shows what really happened.
        assertThat(requests.findById(request.getId()).orElseThrow()
                .getDecisions().get(0).getDecision())
                .isEqualTo(ReviewDecision.MORE_INFO);
    }

    /* --------------------------------------------------------- duplicates */

    @Test
    @DisplayName("One decision cannot be applied twice")
    void aClosedReviewCannotBeDecidedAgain() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                "Good", Map.of(evidence.getId(), EvidenceTier.ISSUER));

        assertThatThrownBy(() -> verification.decide(
                reviewer, request.getId(), ReviewDecision.APPROVED, "Again",
                Map.of(evidence.getId(), EvidenceTier.AUTO)))
                .hasMessageContaining("already been closed");

        assertThat(decisions.countByReviewer(reviewer)).isEqualTo(1);
    }

    @Test
    @DisplayName("A skill cannot be submitted twice at once")
    void aSecondSubmissionWhilePendingIsRefused() {
        verification.submitSkill(student.getStudent(), skill.getId(), "First");

        assertThatThrownBy(() -> verification.submitSkill(
                student.getStudent(), skill.getId(), "Second"))
                .hasMessageContaining("already waiting for review");
    }

    @Test
    @DisplayName("An already verified skill cannot be resubmitted")
    void averifiedSkillCannotBeResubmitted() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");
        verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                "Good", Map.of(evidence.getId(), EvidenceTier.AUTO));

        assertThatThrownBy(() -> verification.submitSkill(
                student.getStudent(), skill.getId(), "Again"))
                .hasMessageContaining("already verified");
    }

    @Test
    @DisplayName("The same link cannot be filed twice under one skill")
    void duplicateEvidenceIsRefused() {
        assertThatThrownBy(() -> evidenceService.add(
                student.getStudent(), new EvidenceService.Submission(
                        skill.getId(), "Same link again", EvidenceKind.PROJECT,
                        null, "https://example.com/repo", 4, LocalDate.now(), null), null))
                .hasMessageContaining("already filed under this skill");
    }

    @Test
    @DisplayName("The same skill name cannot be claimed twice")
    void duplicateSkillIsRefused() {
        assertThatThrownBy(() -> skillService.add(student.getStudent(), "java",
                SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.BASIC))
                .hasMessageContaining("already on your profile");
    }

    /* ------------------------------------------------------- submission bar */

    @Test
    @DisplayName("A skill with no evidence cannot be submitted")
    void evidenceIsRequiredBeforeReview() {
        Skill bare = skillService.add(student.getStudent(), "Python",
                SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.BASIC);

        assertThatThrownBy(() -> verification.submitSkill(
                student.getStudent(), bare.getId(), "Please review"))
                .hasMessageContaining("at least one piece of evidence");
    }

    @Test
    @DisplayName("Evidence always enters at the self-reported tier")
    void newEvidenceIsNeverBornVerified() {
        Evidence fresh = evidenceService.add(student.getStudent(),
                new EvidenceService.Submission(skill.getId(), "Another",
                        EvidenceKind.CERTIFICATE, null,
                        "https://example.com/certificate", 5, LocalDate.now(), null), null);

        assertThat(fresh.getTier()).isEqualTo(EvidenceTier.SELF);
        assertThat(fresh.isVerified()).isFalse();
    }

    /* ----------------------------------------------------------- locking */

    @Test
    @DisplayName("A pending claim and its evidence are locked")
    void pendingWorkCannotBeChanged() {
        verification.submitSkill(student.getStudent(), skill.getId(), "Please review");

        assertThatThrownBy(() -> evidenceService.add(
                student.getStudent(), new EvidenceService.Submission(
                        skill.getId(), "Sneaking one in", EvidenceKind.PROJECT,
                        null, "https://example.com/new", 5, LocalDate.now(), null), null))
                .hasMessageContaining("being reviewed");

        assertThatThrownBy(() -> evidenceService.remove(
                student.getStudent(), evidence.getId()))
                .hasMessageContaining("cannot withdraw its evidence");

        assertThatThrownBy(() -> skillService.update(
                student.getStudent(), skill.getId(), null, SkillLevel.BASIC))
                .hasMessageContaining("being reviewed");
    }

    @Test
    @DisplayName("A verified skill cannot be re-levelled or have its proof removed")
    void verifiedWorkIsFrozen() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");
        verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                "Good", Map.of(evidence.getId(), EvidenceTier.AUTO));

        // Re-levelling would change what the reviewer approved.
        assertThatThrownBy(() -> skillService.update(
                student.getStudent(), skill.getId(), null, SkillLevel.BASIC))
                .hasMessageContaining("verified skill cannot be re-levelled");

        // Removing the proof would leave a verified skill standing on nothing.
        assertThatThrownBy(() -> evidenceService.remove(
                student.getStudent(), evidence.getId()))
                .hasMessageContaining("Verified evidence cannot be removed");

        // And the record cannot be erased.
        assertThatThrownBy(() -> skillService.remove(student.getStudent(), skill.getId()))
                .hasMessageContaining("verification record");
    }

    /* ------------------------------------------------------- achievements */

    @Test
    @DisplayName("A portfolio item follows the same workflow and is awarded once")
    void achievementsGoThroughReviewToo() {
        Achievement internship = achievementService.add(student.getStudent(),
                new AchievementService.Submission(
                        AchievementType.INTERNSHIP, "Backend intern", "Example Corp",
                        "Software Engineering Intern", "Worked on a billing service.",
                        "Java", null, "https://example.com/letter", null,
                        LocalDate.now().minusMonths(6), LocalDate.now().minusMonths(4),
                        false, null));

        assertThat(scoring.reputationOf(student.getStudent()).achievementPoints()).isZero();

        VerificationRequest request = verification.submitAchievement(
                student.getStudent(), internship.getId(),
                SkillCategory.PROGRAMMING_LANGUAGES, "Letter attached");

        verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                "Confirmed with the organisation.", Map.of());

        ScoringService.Reputation reputation = scoring.reputationOf(student.getStudent());

        assertThat(achievements.findById(internship.getId()).orElseThrow().getStatus())
                .isEqualTo(VerificationStatus.VERIFIED);
        assertThat(reputation.achievementAwards()).hasSize(1);
        assertThat(reputation.achievementPoints())
                .isEqualTo(scoring.config().pointsFor(AchievementType.INTERNSHIP));
    }

    @Test
    @DisplayName("A portfolio item with nothing to check cannot be submitted")
    void anAchievementNeedsSomethingCheckable() {
        Achievement bare = achievementService.add(student.getStudent(),
                new AchievementService.Submission(
                        AchievementType.PROJECT, "Untraceable project", null, null,
                        "Trust me.", null, null, null, null,
                        null, LocalDate.now(), false, null));

        assertThatThrownBy(() -> verification.submitAchievement(
                student.getStudent(), bare.getId(),
                SkillCategory.PROGRAMMING_LANGUAGES, null))
                .hasMessageContaining("so a reviewer has something to check");
    }

    /* ------------------------------------------------- trail and messages */

    @Test
    @DisplayName("Every decision writes an audit entry and tells the student")
    void decisionsAreAuditedAndNotified() {
        long auditBefore = auditLog.count();

        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");
        verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                "Confirmed.", Map.of(evidence.getId(), EvidenceTier.AUTO));

        assertThat(auditLog.count()).isGreaterThan(auditBefore);
        assertThat(auditLog.findTop100ByOrderByOccurredAtDesc())
                .anyMatch(e -> e.getAction().equals(AuditService.VERIFICATION_DECIDED)
                        && e.getActor().equals(reviewer.getEmail()));

        assertThat(notifications.latestFor(accounts.findById(student.getId()).orElseThrow()))
                .anyMatch(n -> n.getMessage().contains("verified"));
    }

    @Test
    @DisplayName("Decision history survives and is attributed")
    void historyIsAttributed() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");
        verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                "Confirmed.", Map.of(evidence.getId(), EvidenceTier.ISSUER));

        assertThat(verification.decisionCountFor(reviewer)).isEqualTo(1);
        assertThat(verification.historyFor(reviewer)).hasSize(1);

        VerificationRequest closed = requests.findById(request.getId()).orElseThrow();
        assertThat(closed.getClosedBy().getId()).isEqualTo(reviewer.getId());
        assertThat(closed.getClosedAt()).isNotNull();
        assertThat(closed.getDecisions().get(0).getTierGranted())
                .isEqualTo(EvidenceTier.ISSUER);
    }

    @Test
    @DisplayName("An unknown evidence id in the decision has no effect")
    void forgedEvidenceIdsAreIgnored() {
        VerificationRequest request = verification.submitSkill(
                student.getStudent(), skill.getId(), "Please review");

        Map<Long, EvidenceTier> tampered = new HashMap<>();
        tampered.put(999_999L, EvidenceTier.AUTO);

        // The service only looks at evidence that belongs to the skill under
        // review, so this is the same as sending nothing.
        assertThatThrownBy(() -> verification.decide(
                reviewer, request.getId(), ReviewDecision.APPROVED, "Good", tampered))
                .hasMessageContaining("grade at least one piece of evidence");
    }
}
