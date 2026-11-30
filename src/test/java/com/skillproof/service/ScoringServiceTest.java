package com.skillproof.service;

import com.skillproof.config.ScoringProperties;
import com.skillproof.domain.*;
import com.skillproof.repo.ReputationSnapshotRepository;
import com.skillproof.repo.SkillRepository;
import com.skillproof.repo.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for the reputation engine.
 *
 * <p>These are deliberately written against the four rules the specification
 * calls out, because those are the claims the whole platform rests on: an
 * unverified claim earns nothing, nothing is counted twice, rejected work earns
 * nothing, and endorsements cannot substitute for review.
 *
 * <p>No Spring context and no database: the engine is a pure function of the
 * objects handed to it, which is exactly why it can be tested like this.
 */
class ScoringServiceTest {

    private ScoringProperties config;
    private ScoringService scoring;
    private Student student;

    @BeforeEach
    void setUp() {
        config = new ScoringProperties();
        scoring = new ScoringService(
                config,
                mock(SkillRepository.class),
                mock(StudentRepository.class),
                mock(ReputationSnapshotRepository.class));

        student = new Student("Test Student", "Test College", "test@example.com");
        setId(student, 1L);
    }

    /* ------------------------------------------------------------ rule one */

    @Nested
    @DisplayName("Rule: an unverified claim earns nothing")
    class UnverifiedEarnsNothing {

        @Test
        void unverifiedSkillWithStrongEvidenceEarnsZero() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.UNVERIFIED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            ScoringService.Reputation reputation = scoring.reputationOf(student);

            assertThat(reputation.total()).isZero();
            assertThat(reputation.skillPoints()).isZero();
            assertThat(reputation.skillAwards()).isEmpty();
        }

        @Test
        void pendingSkillEarnsZero() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.PENDING);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            assertThat(scoring.reputationOf(student).total()).isZero();
        }

        @Test
        void unverifiedAchievementEarnsZero() {
            addAchievement(AchievementType.INTERNSHIP, VerificationStatus.UNVERIFIED);

            ScoringService.Reputation reputation = scoring.reputationOf(student);

            assertThat(reputation.achievementPoints()).isZero();
            assertThat(reputation.achievementAwards()).isEmpty();
        }

        @Test
        void verifyingTheSameSkillThenMakesItEarn() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.UNVERIFIED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            assertThat(scoring.reputationOf(student).total()).isZero();

            skill.applyStatus(VerificationStatus.VERIFIED);

            assertThat(scoring.reputationOf(student).total())
                    .isGreaterThanOrEqualTo(config.getVerifiedSkillAdvanced());
        }
    }

    /* ------------------------------------------------------------ rule two */

    @Nested
    @DisplayName("Rule: rejected work earns nothing")
    class RejectedEarnsNothing {

        @Test
        void rejectedSkillEarnsZero() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.REJECTED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            assertThat(scoring.reputationOf(student).total()).isZero();
        }

        @Test
        void rejectedAchievementEarnsZero() {
            addAchievement(AchievementType.PROJECT, VerificationStatus.REJECTED);

            assertThat(scoring.reputationOf(student).achievementPoints()).isZero();
        }
    }

    /* ---------------------------------------------------------- rule three */

    @Nested
    @DisplayName("Rule: nothing is counted twice")
    class NoDoubleCounting {

        @Test
        void eachAchievementIsAwardedExactlyOnceUnderItsOwnType() {
            addAchievement(AchievementType.PROJECT, VerificationStatus.VERIFIED);
            addAchievement(AchievementType.INTERNSHIP, VerificationStatus.VERIFIED);

            ScoringService.Reputation reputation = scoring.reputationOf(student);

            assertThat(reputation.achievementAwards()).hasSize(2);
            assertThat(reputation.achievementPoints()).isEqualTo(
                    config.getVerifiedProject() + config.getVerifiedInternship());
        }

        @Test
        void theBreakdownAddsUpExactlyToTheHeadlineTotal() {
            Skill a = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(a, EvidenceTier.AUTO, 5, 1);
            addEvidence(a, EvidenceTier.ISSUER, 3, 6);

            Skill b = addSkill("React", SkillCategory.WEB_DEVELOPMENT,
                    SkillLevel.INTERMEDIATE, VerificationStatus.VERIFIED);
            addEvidence(b, EvidenceTier.ISSUER, 4, 2);

            addAchievement(AchievementType.PROJECT, VerificationStatus.VERIFIED);

            ScoringService.Reputation r = scoring.reputationOf(student);

            int summed = r.skillAwards().stream().mapToInt(ScoringService.SkillAward::total).sum()
                    + r.achievementAwards().stream()
                        .mapToInt(ScoringService.AchievementAward::points).sum()
                    + r.endorsementPoints();

            // This is what makes the displayed breakdown defensible rather than
            // approximately right.
            assertThat(r.total()).isEqualTo(summed);
        }

        @Test
        void aSkillAwardIsItsBasePlusItsOwnQualityBonus() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            ScoringService.SkillAward award = scoring.reputationOf(student).skillAwards().get(0);

            assertThat(award.total()).isEqualTo(award.basePoints() + award.qualityBonus());
            assertThat(award.basePoints()).isEqualTo(config.getVerifiedSkillAdvanced());
        }
    }

    /* ----------------------------------------------------------- rule four */

    @Nested
    @DisplayName("Rule: endorsements cannot substitute for verification")
    class EndorsementsAreWeak {

        @Test
        void endorsementsOnAnUnverifiedSkillEarnNothing() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.UNVERIFIED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);
            for (int i = 0; i < 20; i++) {
                addEndorsement(skill, Role.VERIFIER, "endorser" + i + "@example.com");
            }

            ScoringService.Reputation reputation = scoring.reputationOf(student);

            assertThat(reputation.endorsementPoints()).isZero();
            assertThat(reputation.total()).isZero();
        }

        @Test
        void onlyTheConfiguredNumberPerSkillIsCounted() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            int flood = config.getEndorsementsCountedPerSkill() + 7;
            for (int i = 0; i < flood; i++) {
                addEndorsement(skill, Role.VERIFIER, "endorser" + i + "@example.com");
            }

            ScoringService.EndorsementAward award =
                    scoring.reputationOf(student).endorsements();

            assertThat(award.counted()).isEqualTo(config.getEndorsementsCountedPerSkill());
            assertThat(award.ignoredOverPerSkillLimit())
                    .isEqualTo(flood - config.getEndorsementsCountedPerSkill());
        }

        @Test
        void theEndorsementComponentIsCappedAsAShareOfVerifiedWork() {
            // One modest verified skill, then a flood of endorsements across
            // many verified skills, to push the raw endorsement figure above the
            // cap.
            for (int s = 0; s < 6; s++) {
                Skill skill = addSkill("Skill" + s, SkillCategory.PROGRAMMING_LANGUAGES,
                        SkillLevel.BASIC, VerificationStatus.VERIFIED);
                addEvidence(skill, EvidenceTier.SELF, 1, 40);
                for (int i = 0; i < config.getEndorsementsCountedPerSkill(); i++) {
                    addEndorsement(skill, Role.ADMIN, "admin" + s + "-" + i + "@example.com");
                }
            }

            ScoringService.Reputation r = scoring.reputationOf(student);
            int cap = (int) Math.floor(r.verifiedWorkPoints() * config.getEndorsementShareCap());

            assertThat(r.endorsements().wasCapped()).isTrue();
            assertThat(r.endorsementPoints()).isEqualTo(cap);
            assertThat(r.endorsementPoints()).isLessThanOrEqualTo(cap);
        }

        @Test
        void aStudentWithNoVerifiedWorkGetsNothingFromEndorsements() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.UNVERIFIED);
            for (int i = 0; i < 50; i++) {
                addEndorsement(skill, Role.ADMIN, "admin" + i + "@example.com");
            }

            // The cap is a share of verified work, and verified work is zero,
            // so there is nothing for endorsements to multiply.
            assertThat(scoring.reputationOf(student).total()).isZero();
        }

        @Test
        void selfEndorsementIsIgnoredEvenIfItReachesTheEngine() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            // The write path refuses this; the engine refuses it a second time.
            addEndorsement(skill, Role.STUDENT, student.getEmail());

            assertThat(scoring.reputationOf(student).endorsements().counted()).isZero();
        }

        @Test
        void anEndorsementFromTheSameCollegeIsWorthLessThanOneFromOutside() {
            Skill insider = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(insider, EvidenceTier.AUTO, 5, 0);
            addEndorsement(insider, Role.STUDENT, "peer@example.com", student.getCollege());

            int sameCollege = scoring.reputationOf(student).endorsements().rawPoints();

            // Rebuild with an outside endorser instead.
            setUp();
            Skill outsider = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(outsider, EvidenceTier.AUTO, 5, 0);
            addEndorsement(outsider, Role.STUDENT, "peer@example.com", "Another College");

            int elsewhere = scoring.reputationOf(student).endorsements().rawPoints();

            assertThat(sameCollege).isLessThan(elsewhere);
        }
    }

    /* ------------------------------------------------- evidence strength */

    @Nested
    @DisplayName("Evidence strength")
    class Strength {

        @Test
        void noEvidenceMeansNoStrength() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);

            ScoringService.SkillStrength s = scoring.strengthOf(skill);

            assertThat(s.strength()).isZero();
            assertThat(s.hasEvidence()).isFalse();
            assertThat(s.confidence()).isEqualTo("Low");
        }

        @Test
        void selfReportedEvidenceIsWorthAlmostNothing() {
            Skill selfOnly = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);
            addEvidence(selfOnly, EvidenceTier.SELF, 5, 0);

            // This is the whole point of the platform: uploading something and
            // calling it proof moves the number barely at all.
            assertThat(scoring.strengthOf(selfOnly).strength()).isLessThan(5);
        }

        @Test
        void aVerifiedTierIsWorthFarMoreThanSelfReported() {
            Skill weak = addSkill("A", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);
            addEvidence(weak, EvidenceTier.SELF, 4, 0);

            Skill strong = addSkill("B", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);
            addEvidence(strong, EvidenceTier.AUTO, 4, 0);

            assertThat(scoring.strengthOf(strong).strength())
                    .isGreaterThan(scoring.strengthOf(weak).strength() * 5);
        }

        @Test
        void tenWeakPiecesDoNotBeatOneStrongPiece() {
            Skill many = addSkill("A", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);
            for (int i = 0; i < 10; i++) {
                addEvidence(many, EvidenceTier.SELF, 2, 0);
            }

            Skill one = addSkill("B", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);
            addEvidence(one, EvidenceTier.AUTO, 4, 0);

            // Diminishing returns are what make padding a profile pointless.
            assertThat(scoring.strengthOf(one).strength())
                    .isGreaterThan(scoring.strengthOf(many).strength());
        }

        @Test
        void olderEvidenceCountsLessButNeverNothing() {
            Skill recent = addSkill("A", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);
            addEvidence(recent, EvidenceTier.AUTO, 4, 0);

            Skill old = addSkill("B", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.UNVERIFIED);
            addEvidence(old, EvidenceTier.AUTO, 4, 120);

            int recentStrength = scoring.strengthOf(recent).strength();
            int oldStrength = scoring.strengthOf(old).strength();

            assertThat(oldStrength).isLessThan(recentStrength);
            // The floor means a years-old verified internship is still proof.
            assertThat(oldStrength).isGreaterThan(0);
        }

        @Test
        void strengthNeverExceedsOneHundred() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            for (int i = 0; i < 40; i++) {
                addEvidence(skill, EvidenceTier.AUTO, 5, 0);
            }

            assertThat(scoring.strengthOf(skill).strength()).isBetween(0, 100);
        }

        @Test
        void confidenceNeedsTwoVerifiedPiecesAndRealComplexity() {
            Skill one = addSkill("A", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.VERIFIED);
            addEvidence(one, EvidenceTier.AUTO, 4, 0);
            assertThat(scoring.strengthOf(one).confidence()).isEqualTo("Medium");

            Skill two = addSkill("B", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.VERIFIED);
            addEvidence(two, EvidenceTier.AUTO, 4, 0);
            addEvidence(two, EvidenceTier.ISSUER, 3, 2);
            assertThat(scoring.strengthOf(two).confidence()).isEqualTo("High");
        }
    }

    /* --------------------------------------------------- domain attribution */

    @Nested
    @DisplayName("Domain attribution")
    class Domains {

        @Test
        void domainPointsSumToTheSkillComponent() {
            Skill java = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(java, EvidenceTier.AUTO, 5, 1);

            Skill react = addSkill("React", SkillCategory.WEB_DEVELOPMENT,
                    SkillLevel.INTERMEDIATE, VerificationStatus.VERIFIED);
            addEvidence(react, EvidenceTier.ISSUER, 3, 2);

            ScoringService.Reputation r = scoring.reputationOf(student);

            int domainTotal = r.domains().stream()
                    .mapToInt(ScoringService.DomainScore::points).sum();

            assertThat(domainTotal).isEqualTo(r.skillPoints());
            assertThat(r.domains()).hasSize(2);
        }

        @Test
        void domainsAreOrderedStrongestFirst() {
            Skill advanced = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(advanced, EvidenceTier.AUTO, 5, 0);

            Skill basic = addSkill("Writing", SkillCategory.CONTENT_WRITING,
                    SkillLevel.BASIC, VerificationStatus.VERIFIED);
            addEvidence(basic, EvidenceTier.ISSUER, 1, 0);

            ScoringService.Reputation r = scoring.reputationOf(student);

            assertThat(r.topDomain().category())
                    .isEqualTo(SkillCategory.PROGRAMMING_LANGUAGES);
            assertThat(r.domains().get(0).points())
                    .isGreaterThanOrEqualTo(r.domains().get(1).points());
        }
    }

    /* ------------------------------------------------------- configurability */

    /**
     * Kept in a nested class on purpose.
     *
     * <p>Surefire attributes a top-level test method to the first nested class
     * it reports, so a mixed class produces per-class counts that do not match
     * the methods in it. The tests all still run, but the report is misleading.
     * Every test in this file lives inside a nested class so that the counts can
     * be read at face value.
     */
    @Nested
    @DisplayName("Model configuration and edge cases")
    class Configurability {

        @Test
        @DisplayName("Changing configuration changes the model, with nothing hard coded")
        void theModelFollowsConfiguration() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.ADVANCED, VerificationStatus.VERIFIED);
            addEvidence(skill, EvidenceTier.AUTO, 5, 0);

            int before = scoring.reputationOf(student).total();

            config.setVerifiedSkillAdvanced(config.getVerifiedSkillAdvanced() * 2);

            assertThat(scoring.reputationOf(student).total()).isGreaterThan(before);
        }

        @Test
        @DisplayName("A student with nothing at all scores zero rather than failing")
        void emptyProfileScoresZero() {
            ScoringService.Reputation r = scoring.reputationOf(student);

            assertThat(r.total()).isZero();
            assertThat(r.domains()).isEmpty();
            assertThat(r.topDomain()).isNull();
            assertThat(r.rulesVersion()).isEqualTo(config.getRulesVersion());
        }

        /** Guards the fixture helper, so a broken fixture cannot pass silently. */
        @Test
        @DisplayName("The fixture helper actually sets identifiers")
        void fixtureHelperActuallySetsIdentifiers() {
            Skill skill = addSkill("Java", SkillCategory.PROGRAMMING_LANGUAGES,
                    SkillLevel.BASIC, VerificationStatus.VERIFIED);

            assertThat(skill.getId()).isNotNull();
            assertThat(student.getId()).isEqualTo(1L);
            assertThat(List.of(skill)).allMatch(s -> s.getStudent() == student);
        }
    }

    /* ------------------------------------------------------------- fixtures */

    private Skill addSkill(String name, SkillCategory category,
                           SkillLevel level, VerificationStatus status) {
        Skill skill = new Skill(student, name, category, level);
        skill.applyStatus(status);
        setId(skill, (long) (student.getSkills().size() + 1));
        student.getSkills().add(skill);
        return skill;
    }

    private Evidence addEvidence(Skill skill, EvidenceTier tier,
                                 int complexity, int monthsAgo) {
        Evidence evidence = new Evidence(skill, "Evidence", EvidenceKind.PROJECT);
        evidence.applyTier(tier);
        evidence.setComplexity(complexity);
        evidence.setCompletedOn(LocalDate.now().minusMonths(monthsAgo));
        setId(evidence, (long) (skill.getEvidence().size() + 1));
        skill.getEvidence().add(evidence);
        return evidence;
    }

    private void addAchievement(AchievementType type, VerificationStatus status) {
        Achievement achievement = new Achievement(student, type, type.getLabel() + " item");
        achievement.applyStatus(status);
        setId(achievement, (long) (student.getAchievements().size() + 1));
        student.getAchievements().add(achievement);
    }

    private void addEndorsement(Skill skill, Role role, String endorserEmail) {
        addEndorsement(skill, role, endorserEmail, "Other College");
    }

    private void addEndorsement(Skill skill, Role role,
                                String endorserEmail, String endorserCollege) {
        Student endorserProfile = null;
        if (role == Role.STUDENT) {
            endorserProfile = new Student("Endorser", endorserCollege, endorserEmail);
            setId(endorserProfile, Math.abs((long) endorserEmail.hashCode()) + 1000);
        }

        Account endorser = new Account(endorserEmail, "hash", role, endorserProfile);
        setId(endorser, Math.abs((long) endorserEmail.hashCode()) + 2000);

        Endorsement endorsement = new Endorsement(
                skill, endorser, "Worked together", "They did the work.");
        setId(endorsement, (long) (skill.getEndorsements().size() + 1));
        skill.getEndorsements().add(endorsement);
    }

    /**
     * Sets a generated identifier on an entity.
     *
     * <p>The engine compares identities to spot self-endorsement, and these
     * objects never reach a database in this test, so they need ids. Reflection
     * is the honest way to do that without adding a setter to production code
     * purely for the benefit of a test.
     */
    private static void setId(Object entity, Long id) {
        try {
            Class<?> type = entity.getClass();
            Field field = null;
            while (type != null && field == null) {
                try {
                    field = type.getDeclaredField("id");
                } catch (NoSuchFieldException notHere) {
                    type = type.getSuperclass();
                }
            }
            if (field == null) {
                throw new IllegalStateException("No id field on " + entity.getClass());
            }
            field.setAccessible(true);
            field.set(entity, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not set the test id", e);
        }
    }

}
