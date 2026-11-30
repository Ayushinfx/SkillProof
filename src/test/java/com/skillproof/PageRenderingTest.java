package com.skillproof;

import com.skillproof.domain.*;
import com.skillproof.repo.AccountRepository;
import com.skillproof.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Renders every page against realistic data.
 *
 * <p>This suite exists because of a bug that a status-code sweep failed to
 * catch. An invalid Thymeleaf expression on the evidence page
 * ({@code s.isPending()} written outside a {@code ${...}} block) only blows up
 * when the surrounding {@code th:each} actually iterates, so it needed a
 * student who owned skills to surface at all.
 *
 * <p>MockMvc resolves and renders the view, so a template that fails to parse
 * fails the test rather than quietly returning a truncated page. Each
 * assertion checks the status, that a body was actually produced, and that a
 * recognisable marker from the page is present, because a 200 carrying half a
 * page is still a broken page.
 *
 * <p>The fixture deliberately covers every verification state, since several
 * templates branch on status and a fixture with only unverified claims would
 * leave those branches unrendered.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PageRenderingTest {

    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired PasswordEncoder passwords;

    @Autowired AccountService accountService;
    @Autowired SkillService skillService;
    @Autowired EvidenceService evidenceService;
    @Autowired AchievementService achievementService;
    @Autowired EndorsementService endorsementService;
    @Autowired VerificationService verification;
    @Autowired ProfileService profiles;

    private Account student;
    private Account peer;
    private Account reviewer;
    private Account admin;
    private String slug;
    private Long verifiedSkillId;
    private Long openRequestId;

    /**
     * Builds a student whose portfolio exercises every state a template can
     * branch on: verified, pending, rejected and unverified, with evidence,
     * achievements, endorsements and an open review in the queue.
     */
    @BeforeEach
    void setUp() {
        student = accountService.register("Render Student", "Test College",
                "render@example.com", "password123");
        peer = accountService.register("Peer Student", "Other College",
                "peer@example.com", "password123");

        admin = accounts.save(new Account("render-admin@example.com",
                passwords.encode("password123"), Role.ADMIN, null));
        reviewer = accounts.save(new Account("render-reviewer@example.com",
                passwords.encode("password123"), Role.VERIFIER, null));

        accountService.grantScope(admin, reviewer.getId(),
                SkillCategory.PROGRAMMING_LANGUAGES);
        accountService.grantScope(admin, reviewer.getId(),
                SkillCategory.WEB_DEVELOPMENT);
        accountService.grantScope(admin, reviewer.getId(),
                SkillCategory.LEADERSHIP);

        slug = student.getStudent().getSlug();

        // 1. A verified skill, so the verified branches render.
        Skill verified = skillService.add(student.getStudent(), "Java",
                SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.ADVANCED);
        Evidence verifiedEvidence = evidenceService.add(student.getStudent(),
                new EvidenceService.Submission(verified.getId(), "A real project",
                        EvidenceKind.PROJECT, "Built and shipped it.",
                        "https://example.com/repo", 4,
                        LocalDate.now().minusMonths(2), null), null);
        VerificationRequest approved = verification.submitSkill(
                student.getStudent(), verified.getId(), "Please review");
        verification.decide(reviewer, approved.getId(), ReviewDecision.APPROVED,
                "Checked the repository.",
                Map.of(verifiedEvidence.getId(), EvidenceTier.AUTO));
        verifiedSkillId = verified.getId();

        // 2. A rejected skill, so the rejection branches render.
        Skill rejected = skillService.add(student.getStudent(), "Leadership",
                SkillCategory.LEADERSHIP, SkillLevel.INTERMEDIATE);
        evidenceService.add(student.getStudent(),
                new EvidenceService.Submission(rejected.getId(), "Led a team",
                        EvidenceKind.ENDORSEMENT_LETTER, null,
                        "https://example.com/letter", 3, LocalDate.now(), null), null);
        VerificationRequest refused = verification.submitSkill(
                student.getStudent(), rejected.getId(), "Please review");
        verification.decide(reviewer, refused.getId(), ReviewDecision.REJECTED,
                "Not enough to go on.", Map.of());

        // 3. A pending skill. This is the state that surfaced the original bug.
        Skill pending = skillService.add(student.getStudent(), "React",
                SkillCategory.WEB_DEVELOPMENT, SkillLevel.INTERMEDIATE);
        evidenceService.add(student.getStudent(),
                new EvidenceService.Submission(pending.getId(), "A web application",
                        EvidenceKind.PROJECT, null, "https://example.com/web",
                        3, LocalDate.now(), null), null);
        openRequestId = verification.submitSkill(
                student.getStudent(), pending.getId(), "Please review").getId();

        // 4. An unverified skill with no evidence at all.
        skillService.add(student.getStudent(), "Python",
                SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.BASIC);

        // 5. Portfolio items, one of each kind that needs different fields.
        achievementService.add(student.getStudent(), new AchievementService.Submission(
                AchievementType.PROJECT, "A shipped project", null, "Lead developer",
                "It does a useful thing.", "Java, Spring Boot",
                "https://example.com/repo", "https://example.com/demo", null,
                LocalDate.now().minusMonths(6), LocalDate.now().minusMonths(1),
                true, "Wrote the backend"));
        achievementService.add(student.getStudent(), new AchievementService.Submission(
                AchievementType.CERTIFICATION, "A certification", "An Issuer", null,
                "A credential.", null, null, "https://example.com/credential", null,
                null, LocalDate.now().minusMonths(3), false, null));

        // 6. An endorsement on the verified skill, from somebody else.
        endorsementService.endorse(peer, verifiedSkillId,
                "Worked together", "They did the difficult part.");

        // 7. An open report, so the administration reports page has a row.
        profiles.report(peer, student.getStudent().getId(),
                "This claim looks questionable.");
    }

    /* ------------------------------------------------------------- helper */

    /** Renders a page and asserts it came back whole. */
    private void renders(String path, String principal, String role, String marker)
            throws Exception {
        MvcResult result = (principal == null
                ? mvc.perform(get(path))
                : mvc.perform(get(path).with(user(principal).roles(role))))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString();

        assertThat(body)
                .as("%s produced no body", path)
                .isNotBlank();
        assertThat(body)
                .as("%s did not contain the expected marker", path)
                .contains(marker);
        // A template that fails mid-render leaves the document unterminated,
        // which is exactly how the original bug presented.
        assertThat(body)
                .as("%s looks truncated: no closing html tag", path)
                .contains("</html>");
    }

    private void asStudent(String path, String marker) throws Exception {
        renders(path, "render@example.com", "STUDENT", marker);
    }

    /* ------------------------------------------------------------- public */

    @Nested
    @DisplayName("Public pages render for an anonymous visitor")
    class PublicPages {

        @Test
        void landing() throws Exception {
            renders("/", null, null, "Prove them");
        }

        @Test
        void howItWorks() throws Exception {
            renders("/how-it-works", null, null, "evidence tiers");
        }

        @Test
        void scoringModel() throws Exception {
            renders("/scoring", null, null, "Evidence strength");
        }

        @Test
        void discover() throws Exception {
            renders("/discover", null, null, "Discover students");
        }

        @Test
        void leaderboard() throws Exception {
            renders("/leaderboard", null, null, "Leaderboards");
        }

        @Test
        void login() throws Exception {
            renders("/login", null, null, "Sign in");
        }

        @Test
        void register() throws Exception {
            renders("/register", null, null, "Create your account");
        }

        @Test
        void publicProfileShowsVerifiedAndUnverified() throws Exception {
            renders("/p/" + slug, null, null, "Render Student");
        }
    }

    /* ------------------------------------------------------------ student */

    @Nested
    @DisplayName("Student pages render with data in every state")
    class StudentPages {

        @Test
        void dashboard() throws Exception {
            asStudent("/dashboard", "Reputation");
        }

        @Test
        void profileEditor() throws Exception {
            asStudent("/profile", "Public address");
        }

        @Test
        void skills() throws Exception {
            asStudent("/skills", "My skills");
        }

        /**
         * The page the original bug was on. It renders a select listing every
         * skill, including a pending one, which is what triggered the invalid
         * expression.
         */
        @Test
        void evidence() throws Exception {
            asStudent("/evidence", "File new evidence");
        }

        @Test
        void achievements() throws Exception {
            asStudent("/achievements", "Portfolio");
        }

        @Test
        void verificationHistory() throws Exception {
            asStudent("/verification", "Verification");
        }

        @Test
        void endorsements() throws Exception {
            asStudent("/endorsements", "Endorsements");
        }

        @Test
        void notifications() throws Exception {
            asStudent("/notifications", "Notifications");
        }

        @Test
        void settings() throws Exception {
            asStudent("/settings", "Change password");
        }

        @Test
        void skillBreakdown() throws Exception {
            asStudent("/skills/" + verifiedSkillId + "/breakdown", "line by line");
        }
    }

    /* ----------------------------------------------------------- reviewer */

    @Nested
    @DisplayName("Reviewer pages render")
    class ReviewerPages {

        @Test
        void queue() throws Exception {
            renders("/verify", "render-reviewer@example.com", "VERIFIER",
                    "Review queue");
        }

        @Test
        void reviewDetail() throws Exception {
            renders("/verify/" + openRequestId, "render-reviewer@example.com",
                    "VERIFIER", "Your decision");
        }
    }

    /* ------------------------------------------------------ administration */

    @Nested
    @DisplayName("Administration pages render")
    class AdminPages {

        private void asAdmin(String path, String marker) throws Exception {
            renders(path, "render-admin@example.com", "ADMIN", marker);
        }

        @Test
        void overview() throws Exception {
            asAdmin("/admin", "Platform overview");
        }

        @Test
        void accountsList() throws Exception {
            asAdmin("/admin/accounts", "Change role");
        }

        @Test
        void verifiers() throws Exception {
            asAdmin("/admin/verifiers", "Verifiers and their scopes");
        }

        @Test
        void reports() throws Exception {
            asAdmin("/admin/reports", "Reported profiles");
        }

        @Test
        void categories() throws Exception {
            asAdmin("/admin/categories", "Skill catalogue");
        }

        @Test
        void auditLog() throws Exception {
            asAdmin("/admin/audit", "Audit log");
        }
    }

    /* -------------------------------------------------------- error pages */

    @Nested
    @DisplayName("Error pages render, for any method")
    class ErrorPages {

        @Test
        void deniedPageRendersOnGet() throws Exception {
            renders("/denied", null, null, "permission");
        }

        /**
         * Spring Security forwards to the access-denied page preserving the
         * original HTTP method, so a refused POST arrives as a POST. When this
         * was mapped to GET only, a refusal produced a 405 and then a 500
         * instead of the denied page.
         */
        @Test
        void deniedPageRendersOnPost() throws Exception {
            mvc.perform(org.springframework.test.web.servlet.request
                            .MockMvcRequestBuilders.post("/denied")
                            .with(org.springframework.security.test.web.servlet.request
                                    .SecurityMockMvcRequestPostProcessors.csrf()))
               .andExpect(status().isOk());
        }

        @Test
        void missingProfileRendersTheNotFoundPage() throws Exception {
            mvc.perform(get("/p/no-such-student"))
               .andExpect(status().isNotFound());
        }
    }
}
