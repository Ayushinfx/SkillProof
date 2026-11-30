package com.skillproof.web;

import com.skillproof.domain.Account;
import com.skillproof.service.AccountService;
import com.skillproof.service.EndorsementService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Giving and viewing endorsements. */
@Controller
public class EndorsementController {

    private final AccountService accounts;
    private final EndorsementService endorsements;

    public EndorsementController(AccountService accounts, EndorsementService endorsements) {
        this.accounts = accounts;
        this.endorsements = endorsements;
    }

    @GetMapping("/endorsements")
    public String mine(Authentication auth, Model model) {
        Account account = accounts.require(auth);

        model.addAttribute("given", endorsements.givenBy(account));
        model.addAttribute("received", account.getStudent() == null
                ? java.util.List.of()
                : endorsements.receivedBy(account.getStudent()));
        return "endorsements";
    }

    /**
     * Endorses one skill. Posted from a public profile, which is where somebody
     * would be when they decide to vouch for a person.
     *
     * <p>The redirect goes back to the profile, which is passed as the slug
     * rather than taken from the referring header, so the destination is always
     * a profile this application resolved itself.
     */
    @PostMapping("/skills/{skillId}/endorse")
    public String endorse(Authentication auth,
                          @PathVariable Long skillId,
                          @RequestParam String slug,
                          @RequestParam String relationship,
                          @RequestParam String comment,
                          RedirectAttributes flash) {

        Account endorser = accounts.require(auth);
        endorsements.endorse(endorser, skillId, relationship, comment);

        flash.addFlashAttribute("success",
                "Endorsement added. It is recorded as your opinion, not as verification.");
        return "redirect:/p/" + slug;
    }
}
