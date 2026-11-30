package com.skillproof;

import com.skillproof.domain.*;
import com.skillproof.repo.*;
import com.skillproof.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The security claims this project makes, tested.
 *
 * <p>Each test here corresponds to a sentence in the specification that would
 * otherwise be an assertion of good intentions: a student cannot verify their
 * own work, a student cannot grant themselves privileges, private evidence
 * stays private, and so on. A failure in this class means the central promise
 * of the platform is broken, which is why they are kept together rather than
 * scattered.
 */
@SpringBootTest
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SecurityRulesTest {

    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired StudentRepository students;
    @Autowired SkillRepository skills;
    @Autowired VerifierAssignmentRepository assignments;
    @Autowired PasswordEncoder passwords;

    @Autowired AccountService accountService;
    @Autowired SkillService skillService;
    @Autowired EvidenceService evidenceService;
    @Autowired EndorsementService endorsementService;
    @Autowired VerificationService verificationService;
    @Autowired ScoringService scoring;

    private Account alice;
    private Account bob;
    private Account verifier;
    private Account admin;
    private Skill aliceSkill;

    @BeforeEach
    void setUp() {
        alice = accountService.register("Alice Example", "College A",
                "alice@example.com", "password123");
        bob = accountService.register("Bob Example", "College B",
                "bob@example.com", "password123");

        admin = accounts.save(new Account("admin@example.com",
                passwords.encode("password123"), Role.ADMIN, null));
        verifier = accounts.save(new Account("verifier@example.com",
                passwords.encode("password123"), Role.VERIFIER, null));

        accountService.grantScope(admin, verifier.getId(),
                SkillCategory.PROGRAMMING_LANGUAGES);

        aliceSkill = skillService.add(alice.getStudent(), "Java",
                SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.ADVANCED);
        evidenceService.add(alice.getStudent(), new EvidenceService.Submission(
                aliceSkill.getId(), "A real project", EvidenceKind.PROJECT,
                "Built and shipped it.", "https://example.com/repo",
                4, LocalDate.now().minusMonths(2), null), null);
    }

    /* ============================================ self-verification */

    @Nested
    @DisplayName("Nobody can verify their own work")
    class NoSelfVerification {

        @Test
        void aStudentCannotReachTheReviewerArea() throws Exception {
            mvc.perform(get("/verify").with(user("alice@example.com").roles("STUDENT")))
               .andExpect(status().isForbidden());
        }

        @Test
        void aStudentCannotPostADecision() throws Exception {
            VerificationRequest request = verificationService.submitSkill(
                    alice.getStudent(), aliceSkill.getId(), "Please review");

            mvc.perform(post("/verify/" + request.getId() + "/decide")
                            .with(user("alice@example.com").roles("STUDENT"))
                            .with(csrf())
                            .param("decision", "APPROVED"))
               .andExpect(status().isForbidden());

            // Still pending, and still worth nothing.
            assertThat(skills.findById(aliceSkill.getId()).orElseThrow().getStatus())
                    .isEqualTo(VerificationStatus.PENDING);
            assertThat(scoring.reputationOf(alice.getStudent()).total()).isZero();
        }

        /**
         * The important case: a reviewer who also has a student portfolio. The
         * role alone would let them through, so the service compares identities.
         */
        @Test
        void aVerifierWhoIsAlsoAStudentCannotReviewTheirOwnSubmission() {
            // Promote Alice to verifier and give her the matching scope.
            accountService.changeRole(admin, alice.getId(), Role.VERIFIER);
            accountService.grantScope(admin, alice.getId(),
                    SkillCategory.PROGRAMMING_LANGUAGES);

            Account aliceAsVerifier = accounts.findById(alice.getId()).orElseThrow();
            VerificationRequest own = verificationService.submitSkill(
                    aliceAsVerifier.getStudent(), aliceSkill.getId(), "Mine");

            assertThatThrownBy(() -> verificationService.decide(
                    aliceAsVerifier, own.getId(), ReviewDecision.APPROVED,
                    "Looks good to me", Map.of()))
                    .hasMessageContaining("your own submission");

            assertThat(skills.findById(aliceSkill.getId()).orElseThrow().getStatus())
                    .isEqualTo(VerificationStatus.PENDING);
        }

        @Test
        void ownSubmissionsAreAbsentFromTheOwnQueue() {
            accountService.changeRole(admin, alice.getId(), Role.VERIFIER);
            accountService.grantScope(admin, alice.getId(),
                    SkillCategory.PROGRAMMING_LANGUAGES);

            Account aliceAsVerifier = accounts.findById(alice.getId()).orElseThrow();
            verificationService.submitSkill(
                    aliceAsVerifier.getStudent(), aliceSkill.getId(), "Mine");

            assertThat(verificationService.queueFor(aliceAsVerifier)).isEmpty();
        }

        @Test
        void aVerifierCannotEvenOpenTheirOwnSubmissionForReview() {
            accountService.changeRole(admin, alice.getId(), Role.VERIFIER);
            accountService.grantScope(admin, alice.getId(),
                    SkillCategory.PROGRAMMING_LANGUAGES);

            Account aliceAsVerifier = accounts.findById(alice.getId()).orElseThrow();
            VerificationRequest own = verificationService.submitSkill(
                    aliceAsVerifier.getStudent(), aliceSkill.getId(), "Mine");

            // The page shows private evidence, so it is guarded as tightly as
            // the action.
            assertThatThrownBy(() ->
                    verificationService.forReview(aliceAsVerifier, own.getId()))
                    .hasMessageContaining("your own submission");
        }
    }

    /* ============================================ reviewer scope */

    @Nested
    @DisplayName("Review authority is limited to assigned categories")
    class ScopeIsEnforced {

        @Test
        void aVerifierCannotDecideOutsideTheirScope() {
            Skill leadership = skillService.add(alice.getStudent(), "Leadership",
                    SkillCategory.LEADERSHIP, SkillLevel.INTERMEDIATE);
            evidenceService.add(alice.getStudent(), new EvidenceService.Submission(
                    leadership.getId(), "Led a team", EvidenceKind.ENDORSEMENT_LETTER,
                    null, "https://example.com/letter", 3, LocalDate.now(), null), null);

            VerificationRequest request = verificationService.submitSkill(
                    alice.getStudent(), leadership.getId(), "Please review");

            // The verifier holds only PROGRAMMING_LANGUAGES.
            assertThatThrownBy(() -> verificationService.decide(
                    verifier, request.getId(), ReviewDecision.APPROVED, "Fine", Map.of()))
                    .hasMessageContaining("not assigned to review");
        }

        @Test
        void aVerifierWithNoScopeSeesAnEmptyQueue() {
            Account unassigned = accounts.save(new Account("fresh@example.com",
                    passwords.encode("password123"), Role.VERIFIER, null));

            assertThat(accountService.scopesOf(unassigned)).isEmpty();
            assertThat(verificationService.queueFor(unassigned)).isEmpty();
        }

        @Test
        void demotingAVerifierRemovesTheirScopes() {
            assertThat(assignments.findByVerifier(verifier)).isNotEmpty();

            accountService.changeRole(admin, verifier.getId(), Role.ADMIN);

            assertThat(assignments.findByVerifier(
                    accounts.findById(verifier.getId()).orElseThrow())).isEmpty();
        }

        @Test
        void anAdministratorMayReviewEveryCategory() {
            assertThat(accountService.scopesOf(admin))
                    .containsExactlyInAnyOrder(SkillCategory.values());
        }
    }

    /* ============================================ privilege escalation */

    @Nested
    @DisplayName("A student cannot grant themselves privileges")
    class NoSelfElevation {

        /**
         * Registration has no role parameter. Sending one anyway must change
         * nothing, which is the difference between a hidden field and an
         * enforced rule.
         */
        @Test
        void addingARoleParameterToRegistrationIsIgnored() throws Exception {
            mvc.perform(post("/register")
                            .with(csrf())
                            .param("name", "Mallory Example")
                            .param("college", "College C")
                            .param("email", "mallory@example.com")
                            .param("password", "password123")
                            .param("confirmPassword", "password123")
                            .param("role", "ADMIN")
                            .param("status", "ACTIVE"))
               .andExpect(status().is3xxRedirection());

            Account created = accounts.findByEmailIgnoreCase("mallory@example.com")
                    .orElseThrow();

            assertThat(created.getRole()).isEqualTo(Role.STUDENT);
        }

        @Test
        void aStudentCannotReachAdministration() throws Exception {
            mvc.perform(get("/admin").with(user("alice@example.com").roles("STUDENT")))
               .andExpect(status().isForbidden());
            mvc.perform(get("/admin/accounts").with(user("alice@example.com").roles("STUDENT")))
               .andExpect(status().isForbidden());
            mvc.perform(get("/admin/audit").with(user("alice@example.com").roles("STUDENT")))
               .andExpect(status().isForbidden());
        }

        @Test
        void aStudentCannotPostARoleChange() throws Exception {
            mvc.perform(post("/admin/accounts/" + alice.getId() + "/role")
                            .with(user("alice@example.com").roles("STUDENT"))
                            .with(csrf())
                            .param("role", "ADMIN"))
               .andExpect(status().isForbidden());

            assertThat(accounts.findById(alice.getId()).orElseThrow().getRole())
                    .isEqualTo(Role.STUDENT);
        }

        @Test
        void aVerifierCannotReachAdministration() throws Exception {
            mvc.perform(get("/admin").with(user("verifier@example.com").roles("VERIFIER")))
               .andExpect(status().isForbidden());
        }

        @Test
        void anAdministratorCannotRemoveTheirOwnAdministratorRights() {
            assertThatThrownBy(() ->
                    accountService.changeRole(admin, admin.getId(), Role.VERIFIER))
                    .hasMessageContaining("your own administrator rights");
        }

        @Test
        void anAdministratorCannotSuspendThemselves() {
            assertThatThrownBy(() ->
                    accountService.setSuspended(admin, admin.getId(), true, "oops"))
                    .hasMessageContaining("your own account");
        }
    }

    /* ============================================ ownership */

    @Nested
    @DisplayName("Records belong to their owner")
    class OwnershipIsEnforced {

        @Test
        void aStudentCannotAddEvidenceToAnotherStudentSkill() {
            assertThatThrownBy(() -> evidenceService.add(
                    bob.getStudent(), new EvidenceService.Submission(
                            aliceSkill.getId(), "Not mine", EvidenceKind.PROJECT,
                            null, "https://example.com/x", 3, LocalDate.now(), null), null))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        }

        @Test
        void aStudentCannotSubmitAnotherStudentSkillForReview() {
            assertThatThrownBy(() -> verificationService.submitSkill(
                    bob.getStudent(), aliceSkill.getId(), "Reviewing someone elses"))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        }

        @Test
        void aStudentCannotDeleteAnotherStudentSkill() {
            assertThatThrownBy(() -> skillService.remove(bob.getStudent(), aliceSkill.getId()))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        }

        @Test
        void aStudentCannotEditAnotherStudentSkill() {
            assertThatThrownBy(() -> skillService.update(
                    bob.getStudent(), aliceSkill.getId(),
                    SkillCategory.WEB_DEVELOPMENT, SkillLevel.BASIC))
                    .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        }
    }

    /* ============================================ private evidence */

    @Nested
    @DisplayName("Private evidence stays private")
    class EvidenceVisibility {

        @Test
        void onlyTheOwnerAndReviewersMayDownloadADocument() {
            Evidence item = evidenceService.of(alice.getStudent()).get(0);

            assertThat(evidenceService.mayDownload(alice, item)).isTrue();
            assertThat(evidenceService.mayDownload(verifier, item)).isTrue();
            assertThat(evidenceService.mayDownload(admin, item)).isTrue();

            assertThat(evidenceService.mayDownload(bob, item)).isFalse();
            assertThat(evidenceService.mayDownload(null, item)).isFalse();
        }

        @Test
        void anAnonymousVisitorIsSentToSignInRatherThanGivenTheFile() throws Exception {
            Evidence item = evidenceService.of(alice.getStudent()).get(0);

            mvc.perform(get("/evidence/" + item.getId() + "/file"))
               .andExpect(status().is3xxRedirection())
               .andExpect(redirectedUrlPattern("**/login"));
        }

        @Test
        void aPublicProfileIsReadableWithoutSigningIn() throws Exception {
            mvc.perform(get("/p/" + alice.getStudent().getSlug()))
               .andExpect(status().isOk());
        }
    }

    /* ============================================ endorsements */

    @Nested
    @DisplayName("Endorsement loops are refused at the write")
    class EndorsementIntegrity {

        @Test
        void aStudentCannotEndorseTheirOwnSkill() {
            assertThatThrownBy(() -> endorsementService.endorse(
                    alice, aliceSkill.getId(), "Myself", "I am great"))
                    .hasMessageContaining("your own skill");
        }

        @Test
        void thesameAccountCannotEndorseOneSkillTwice() {
            endorsementService.endorse(bob, aliceSkill.getId(),
                    "Worked together", "They built the backend.");

            assertThatThrownBy(() -> endorsementService.endorse(
                    bob, aliceSkill.getId(), "Again", "Still great"))
                    .hasMessageContaining("already endorsed");
        }

        @Test
        void aSuspendedAccountCannotEndorse() {
            accountService.setSuspended(admin, bob.getId(), true, "Testing");
            Account suspended = accounts.findById(bob.getId()).orElseThrow();

            assertThatThrownBy(() -> endorsementService.endorse(
                    suspended, aliceSkill.getId(), "Peer", "Nice work"))
                    .hasMessageContaining("suspended");
        }

        @Test
        void anEndorsementDoesNotChangeAVerificationStatus() {
            endorsementService.endorse(bob, aliceSkill.getId(),
                    "Worked together", "They built the backend.");

            Skill reloaded = skills.findById(aliceSkill.getId()).orElseThrow();

            assertThat(reloaded.getStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
            assertThat(scoring.reputationOf(alice.getStudent()).total()).isZero();
        }
    }

    /* ============================================ CSRF */

    @Nested
    @DisplayName("State-changing requests need a CSRF token")
    class CsrfRequired {

        @Test
        void postWithoutATokenIsRefused() throws Exception {
            mvc.perform(post("/skills")
                            .with(user("alice@example.com").roles("STUDENT"))
                            .param("name", "Forged")
                            .param("category", "PROGRAMMING_LANGUAGES")
                            .param("level", "ADVANCED"))
               .andExpect(status().isForbidden());
        }

        @Test
        void postWithATokenSucceeds() throws Exception {
            mvc.perform(post("/skills")
                            .with(user("alice@example.com").roles("STUDENT"))
                            .with(csrf())
                            .param("name", "Legitimate")
                            .param("category", "PROGRAMMING_LANGUAGES")
                            .param("level", "ADVANCED"))
               .andExpect(status().is3xxRedirection());
        }
    }

    /* ============================================ suspension and access */

    /**
     * Kept in a nested class on purpose: Surefire attributes top-level test
     * methods to the first nested class it reports, which makes the per-class
     * counts misleading. Every test in this file lives inside a nested class so
     * the report can be read at face value.
     */
    @Nested
    @DisplayName("Suspension and anonymous access")
    class SuspensionAndAccess {

        @Test
        @DisplayName("A suspended account is disabled for authentication")
        void suspensionDisablesTheAccount() {
            accountService.setSuspended(admin, bob.getId(), true, "Testing");

            Account suspended = accounts.findById(bob.getId()).orElseThrow();

            assertThat(suspended.getStatus()).isEqualTo(AccountStatus.SUSPENDED);
            assertThat(suspended.isActive()).isFalse();
        }

        @Test
        @DisplayName("Anonymous visitors are sent to sign in, not shown the dashboard")
        void protectedPagesRedirectAnonymousVisitors() throws Exception {
            for (String path : new String[] {
                    "/dashboard", "/skills", "/evidence", "/achievements",
                    "/profile", "/settings", "/verification", "/endorsements" }) {
                mvc.perform(get(path))
                   .andExpect(status().is3xxRedirection())
                   .andExpect(redirectedUrlPattern("**/login"));
            }
        }
    }
}
