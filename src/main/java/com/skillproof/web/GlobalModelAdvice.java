package com.skillproof.web;

import com.skillproof.domain.Account;
import com.skillproof.domain.Role;
import com.skillproof.service.AccountService;
import com.skillproof.service.NotificationService;
import com.skillproof.service.ScoringService;
import com.skillproof.service.VerificationService;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Puts the handful of things every page needs into the model: who is signed in,
 * what they are allowed to see, and their unread count.
 *
 * <p>Having this in one place is what lets the navigation template decide what
 * to show from model flags rather than from role strings scattered through the
 * markup. The flags are for display only; every one of them is enforced again
 * by the security configuration and by the services.
 */
@ControllerAdvice
public class GlobalModelAdvice {

    private final AccountService accountService;
    private final NotificationService notifications;
    private final VerificationService verification;
    private final ScoringService scoring;

    public GlobalModelAdvice(AccountService accountService,
                             NotificationService notifications,
                             VerificationService verification,
                             ScoringService scoring) {
        this.accountService = accountService;
        this.notifications = notifications;
        this.verification = verification;
        this.scoring = scoring;
    }

    @ModelAttribute
    public void addCommonAttributes(Model model, Authentication authentication) {
        model.addAttribute("rulesVersion", scoring.rulesVersion());

        Account account = accountService.current(authentication).orElse(null);
        model.addAttribute("account", account);
        model.addAttribute("signedIn", account != null);

        if (account == null) {
            model.addAttribute("isStudent", false);
            model.addAttribute("isReviewer", false);
            model.addAttribute("isAdmin", false);
            model.addAttribute("unseenCount", 0L);
            model.addAttribute("reviewQueueSize", 0L);
            return;
        }

        model.addAttribute("isStudent", account.getStudent() != null);
        model.addAttribute("isReviewer", account.canReview());
        model.addAttribute("isAdmin", account.getRole() == Role.ADMIN);
        model.addAttribute("myStudent", account.getStudent());
        model.addAttribute("unseenCount", notifications.unseenCount(account));
        model.addAttribute("reviewQueueSize",
                account.canReview() ? verification.queueSizeFor(account) : 0L);
    }
}
