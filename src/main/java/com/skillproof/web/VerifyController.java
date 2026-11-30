package com.skillproof.web;

import com.skillproof.domain.*;
import com.skillproof.service.AccountService;
import com.skillproof.service.ScoringService;
import com.skillproof.service.VerificationService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The reviewer interface.
 *
 * <p>Reachable only by a verifier or an administrator, enforced by the security
 * configuration. That is the outer gate; the inner one is in
 * {@link VerificationService}, which re-checks the scope, the ownership and the
 * state of the request on both the page load and the decision. The detail page
 * shows private evidence, so it is checked exactly as carefully as the action.
 */
@Controller
@RequestMapping("/verify")
public class VerifyController {

    private final AccountService accounts;
    private final VerificationService verification;
    private final ScoringService scoring;

    public VerifyController(AccountService accounts,
                            VerificationService verification,
                            ScoringService scoring) {
        this.accounts = accounts;
        this.verification = verification;
        this.scoring = scoring;
    }

    /** The review queue, limited to the scopes this reviewer was granted. */
    @GetMapping
    public String queue(Authentication auth, Model model) {
        Account reviewer = accounts.require(auth);

        model.addAttribute("queue", verification.queueFor(reviewer));
        model.addAttribute("scopes", accounts.scopesOf(reviewer));
        model.addAttribute("history", verification.historyFor(reviewer));
        model.addAttribute("decisionCount", verification.decisionCountFor(reviewer));
        return "verify/queue";
    }

    /** One submission, with everything a reviewer needs to judge it. */
    @GetMapping("/{id}")
    public String review(Authentication auth, @PathVariable Long id, Model model) {
        Account reviewer = accounts.require(auth);
        VerificationRequest request = verification.forReview(reviewer, id);

        // Strength as it stands now, so a reviewer can see what their tier
        // choice would be building on.
        Map<Long, ScoringService.SkillStrength> strengths = new LinkedHashMap<>();
        if (request.getSubjectType() == SubjectType.SKILL) {
            strengths.put(request.getSkill().getId(),
                    scoring.strengthOf(request.getSkill()));
        }

        model.addAttribute("request", request);
        model.addAttribute("strengths", strengths);
        model.addAttribute("assignableTiers", EvidenceTier.assignableOnApproval());
        model.addAttribute("allTiers", EvidenceTier.values());
        model.addAttribute("decisions", ReviewDecision.values());
        return "verify/review";
    }

    /**
     * Records a decision.
     *
     * <p>Per-evidence tiers arrive as request parameters named
     * {@code tier_<evidenceId>}. They are read out of the raw parameter map and
     * converted here, and the service then refuses an approval unless at least
     * one of them reaches a verified tier. The decision cannot be forged by
     * adding parameters: an unknown evidence id simply has no effect, because
     * the service only looks at evidence that actually belongs to the skill
     * under review.
     */
    @PostMapping("/{id}/decide")
    public String decide(Authentication auth,
                         @PathVariable Long id,
                         @RequestParam ReviewDecision decision,
                         @RequestParam(required = false) String reason,
                         @RequestParam Map<String, String> allParams,
                         RedirectAttributes flash) {

        Account reviewer = accounts.require(auth);
        Map<Long, EvidenceTier> tiers = readTiers(allParams);

        verification.decide(reviewer, id, decision, reason, tiers);

        flash.addFlashAttribute("success", switch (decision) {
            case APPROVED -> "Approved. The student reputation has been recalculated.";
            case REJECTED -> "Rejected, and the student has been told why.";
            case MORE_INFO -> "Returned to the student with your request for more information.";
        });
        return "redirect:/verify";
    }

    /**
     * Pulls the per-evidence tier choices out of the submitted parameters.
     * Anything unparseable is skipped rather than defaulted, so a malformed
     * value can never silently become a verified tier.
     */
    private Map<Long, EvidenceTier> readTiers(Map<String, String> params) {
        Map<Long, EvidenceTier> tiers = new HashMap<>();

        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!entry.getKey().startsWith("tier_")) {
                continue;
            }
            String value = entry.getValue();
            if (value == null || value.isBlank()) {
                continue;
            }
            try {
                Long evidenceId = Long.valueOf(entry.getKey().substring("tier_".length()));
                tiers.put(evidenceId, EvidenceTier.valueOf(value));
            } catch (IllegalArgumentException ignored) {
                // Not a usable id or not a real tier name: ignore it entirely.
            }
        }
        return tiers;
    }
}
