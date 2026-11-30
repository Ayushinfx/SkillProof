package com.skillproof.web;

import com.skillproof.domain.*;
import com.skillproof.service.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Platform administration.
 *
 * <p>Guarded twice over. The security configuration keeps everything under
 * /admin to the administrator role, and {@link PreAuthorize} on the class
 * repeats it at the method boundary, so the area stays closed even if a URL
 * rule were ever loosened by mistake. The services then apply the rules an
 * administrator cannot talk their way around: no removing your own
 * administrator rights, no suspending yourself, and no suspending another
 * administrator without demoting them first.
 */
@Controller
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AccountService accounts;
    private final StatsService stats;
    private final ProfileService profiles;
    private final VerificationService verification;
    private final AuditService audit;

    public AdminController(AccountService accounts,
                           StatsService stats,
                           ProfileService profiles,
                           VerificationService verification,
                           AuditService audit) {
        this.accounts = accounts;
        this.stats = stats;
        this.profiles = profiles;
        this.verification = verification;
        this.audit = audit;
    }

    /* --------------------------------------------------------- overview */

    @GetMapping
    public String overview(Model model) {
        model.addAttribute("stats", stats.platform());
        model.addAttribute("openRequests", verification.allOpen());
        model.addAttribute("recentDecisions", verification.recentDecisions());
        model.addAttribute("openReports", profiles.openReports());
        return "admin/overview";
    }

    /* ---------------------------------------------------------- people */

    @GetMapping("/accounts")
    public String accounts(@RequestParam(required = false) String q, Model model) {
        model.addAttribute("accounts", accounts.search(q));
        model.addAttribute("q", q);
        model.addAttribute("roles", Role.values());
        return "admin/accounts";
    }

    @PostMapping("/accounts/{id}/role")
    public String changeRole(Authentication auth,
                             @PathVariable Long id,
                             @RequestParam Role role,
                             RedirectAttributes flash) {
        Account actor = accounts.require(auth);
        accounts.changeRole(actor, id, role);

        flash.addFlashAttribute("success", "Role updated and recorded in the audit log.");
        return "redirect:/admin/accounts";
    }

    @PostMapping("/accounts/{id}/suspend")
    public String suspend(Authentication auth,
                          @PathVariable Long id,
                          @RequestParam(defaultValue = "true") boolean suspended,
                          @RequestParam(required = false) String reason,
                          RedirectAttributes flash) {
        Account actor = accounts.require(auth);
        accounts.setSuspended(actor, id, suspended, reason);

        flash.addFlashAttribute("success",
                suspended ? "Account suspended. It can no longer sign in."
                          : "Account restored.");
        return "redirect:/admin/accounts";
    }

    /* -------------------------------------------------------- verifiers */

    /**
     * Verifier scopes. A verifier with no scope sees an empty queue, which is
     * why this page exists: review authority has to be granted deliberately
     * and per category, rather than coming free with the role.
     */
    @GetMapping("/verifiers")
    public String verifiers(Model model) {
        Map<Long, java.util.List<SkillCategory>> scopes = new LinkedHashMap<>();
        for (Account verifier : accounts.verifiers()) {
            scopes.put(verifier.getId(), accounts.scopesOf(verifier));
        }

        model.addAttribute("verifiers", accounts.verifiers());
        model.addAttribute("scopes", scopes);
        model.addAttribute("technical", SkillCategory.of(SkillGroup.TECHNICAL));
        model.addAttribute("nonTechnical", SkillCategory.of(SkillGroup.NON_TECHNICAL));
        return "admin/verifiers";
    }

    @PostMapping("/verifiers/{id}/scope")
    public String grantScope(Authentication auth,
                             @PathVariable Long id,
                             @RequestParam SkillCategory category,
                             RedirectAttributes flash) {
        Account actor = accounts.require(auth);
        accounts.grantScope(actor, id, category);

        flash.addFlashAttribute("success", "Scope granted.");
        return "redirect:/admin/verifiers";
    }

    @PostMapping("/verifiers/{id}/scope/revoke")
    public String revokeScope(Authentication auth,
                              @PathVariable Long id,
                              @RequestParam SkillCategory category,
                              RedirectAttributes flash) {
        Account actor = accounts.require(auth);
        accounts.revokeScope(actor, id, category);

        flash.addFlashAttribute("success", "Scope revoked.");
        return "redirect:/admin/verifiers";
    }

    /* ---------------------------------------------------------- reports */

    @GetMapping("/reports")
    public String reports(Model model) {
        model.addAttribute("reports", profiles.openReports());
        return "admin/reports";
    }

    @PostMapping("/reports/{id}/resolve")
    public String resolveReport(Authentication auth,
                                @PathVariable Long id,
                                @RequestParam ProfileReport.State outcome,
                                @RequestParam(required = false) String resolution,
                                RedirectAttributes flash) {
        Account actor = accounts.require(auth);
        profiles.resolveReport(actor, id, outcome, resolution);

        flash.addFlashAttribute("success", "Report closed.");
        return "redirect:/admin/reports";
    }

    /* ---------------------------------------------------- skill catalogue */

    /**
     * The skill catalogue. It is a fixed enumeration rather than editable rows,
     * and this page says so plainly instead of offering a form that does
     * nothing. A student cannot invent a category, and every verifier scope
     * maps onto a value the application already knows.
     */
    @GetMapping("/categories")
    public String categories(Model model) {
        model.addAttribute("technical", SkillCategory.of(SkillGroup.TECHNICAL));
        model.addAttribute("nonTechnical", SkillCategory.of(SkillGroup.NON_TECHNICAL));
        model.addAttribute("stats", stats.platform());
        return "admin/categories";
    }

    /* ------------------------------------------------------- audit log */

    @GetMapping("/audit")
    public String auditLog(Model model) {
        model.addAttribute("entries", audit.recent());
        return "admin/audit";
    }
}
