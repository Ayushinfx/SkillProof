package com.skillproof.web;

import com.skillproof.domain.Account;
import com.skillproof.service.*;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * The signed-in landing area.
 *
 * <p>Routing by role happens here rather than in the template: a verifier with
 * no portfolio is sent to their queue, an administrator to the overview, and a
 * student to their own dashboard. Nobody is shown an empty version of a page
 * meant for somebody else.
 */
@Controller
public class DashboardController {

    private final AccountService accounts;
    private final StatsService stats;
    private final NotificationService notifications;
    private final VerificationService verification;

    public DashboardController(AccountService accounts,
                               StatsService stats,
                               NotificationService notifications,
                               VerificationService verification) {
        this.accounts = accounts;
        this.stats = stats;
        this.notifications = notifications;
        this.verification = verification;
    }

    @GetMapping("/dashboard")
    public String dashboard(Authentication authentication, Model model) {
        Account account = accounts.require(authentication);

        if (account.getStudent() == null) {
            return account.getRole() == com.skillproof.domain.Role.ADMIN
                    ? "redirect:/admin"
                    : "redirect:/verify";
        }

        model.addAttribute("dash", stats.dashboardFor(account.getStudent()));
        model.addAttribute("notifications", notifications.latestFor(account));
        return "student/dashboard";
    }

    @GetMapping("/notifications")
    public String notifications(Authentication authentication, Model model) {
        Account account = accounts.require(authentication);
        model.addAttribute("notifications", notifications.latestFor(account));
        return "notifications";
    }

    @PostMapping("/notifications/seen")
    public String markSeen(Authentication authentication) {
        notifications.markAllSeen(accounts.require(authentication));
        return "redirect:/notifications";
    }

    /** The verification history a student sees for their own submissions. */
    @GetMapping("/verification")
    public String myVerifications(Authentication authentication, Model model) {
        var student = accounts.requireStudent(authentication);
        model.addAttribute("requests", verification.requestsOf(student));
        return "student/verification";
    }
}
