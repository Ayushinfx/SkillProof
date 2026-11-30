package com.skillproof.web;

import com.skillproof.domain.*;
import com.skillproof.service.*;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The public profile, and the owner editing their own.
 *
 * <p>The public page is the one place where getting the boundary wrong would
 * matter most, so it is built from a deliberately narrow set of data: verified
 * and unverified claims are both shown, clearly marked, but reviewer notes,
 * rejection reasons and uploaded documents are not on it at all. The only hint
 * that a document exists is a label saying so.
 */
@Controller
public class ProfileController {

    private final AccountService accounts;
    private final ProfileService profiles;
    private final ScoringService scoring;
    private final EndorsementService endorsements;

    public ProfileController(AccountService accounts,
                             ProfileService profiles,
                             ScoringService scoring,
                             EndorsementService endorsements) {
        this.accounts = accounts;
        this.profiles = profiles;
        this.scoring = scoring;
        this.endorsements = endorsements;
    }

    /* ----------------------------------------------------- public view */

    @GetMapping("/p/{slug}")
    public String publicProfile(@PathVariable String slug,
                                Authentication auth,
                                Model model) {
        Student student = profiles.bySlug(slug);
        Account viewer = accounts.current(auth).orElse(null);

        ScoringService.Reputation reputation = scoring.reputationOf(student);

        Map<Long, ScoringService.SkillStrength> strengths = new LinkedHashMap<>();
        Map<Long, Boolean> canEndorse = new LinkedHashMap<>();
        for (Skill skill : student.getSkills()) {
            strengths.put(skill.getId(), scoring.strengthOf(skill));
            canEndorse.put(skill.getId(),
                    viewer != null && endorsements.mayEndorse(viewer, skill));
        }

        boolean isOwner = viewer != null
                && viewer.getStudent() != null
                && viewer.getStudent().getId().equals(student.getId());

        model.addAttribute("student", student);
        model.addAttribute("reputation", reputation);
        model.addAttribute("strengths", strengths);
        model.addAttribute("canEndorse", canEndorse);
        model.addAttribute("isOwner", isOwner);
        model.addAttribute("endorsements", endorsements.receivedBy(student));
        model.addAttribute("groups", SkillGroup.values());
        model.addAttribute("types", AchievementType.values());
        return "profile/public";
    }

    /** Lets a signed-in user raise a report about a profile. */
    @PostMapping("/p/{slug}/report")
    public String report(@PathVariable String slug,
                         Authentication auth,
                         @RequestParam String reason,
                         RedirectAttributes flash) {
        Account reporter = accounts.require(auth);
        Student subject = profiles.bySlug(slug);

        profiles.report(reporter, subject.getId(), reason);
        flash.addFlashAttribute("success",
                "Reported. An administrator will look at it.");
        return "redirect:/p/" + slug;
    }

    /* ------------------------------------------------------ own profile */

    @GetMapping("/profile")
    public String editForm(Authentication auth, Model model) {
        Student student = accounts.requireStudent(auth);

        model.addAttribute("student", student);
        model.addAttribute("completeness", profiles.completeness(student));
        model.addAttribute("completenessHint", profiles.completenessHint(student));
        return "student/profile-edit";
    }

    @PostMapping("/profile")
    public String save(Authentication auth,
                       @RequestParam String name,
                       @RequestParam String college,
                       @RequestParam(required = false) String department,
                       @RequestParam(required = false) String yearOfStudy,
                       @RequestParam(required = false) String bio,
                       @RequestParam(required = false) String interests,
                       @RequestParam(required = false) String photoUrl,
                       @RequestParam(required = false) String githubUrl,
                       @RequestParam(required = false) String linkedinUrl,
                       @RequestParam(required = false) String websiteUrl,
                       RedirectAttributes flash) {

        Student student = accounts.requireStudent(auth);

        profiles.update(student, new ProfileService.Edit(name, college, department, yearOfStudy,
                bio, interests, photoUrl, githubUrl, linkedinUrl, websiteUrl));

        flash.addFlashAttribute("success", "Profile saved.");
        return "redirect:/profile";
    }

    @PostMapping("/profile/address")
    public String changeAddress(Authentication auth,
                                @RequestParam String slug,
                                RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        Student saved = profiles.changeSlug(student, slug);

        flash.addFlashAttribute("success",
                "Your profile is now at /p/" + saved.getSlug());
        return "redirect:/profile";
    }

    /* --------------------------------------------------------- settings */

    @GetMapping("/settings")
    public String settings(Authentication auth, Model model) {
        Account account = accounts.require(auth);

        model.addAttribute("minPasswordLength", AccountService.MIN_PASSWORD_LENGTH);
        model.addAttribute("scopes", account.canReview()
                ? accounts.scopesOf(account)
                : java.util.List.of());
        return "settings";
    }

    @PostMapping("/settings/password")
    public String changePassword(Authentication auth,
                                 @RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 @RequestParam String confirmPassword,
                                 RedirectAttributes flash) {
        Account account = accounts.require(auth);

        if (!newPassword.equals(confirmPassword)) {
            throw new com.skillproof.config.RuleViolationException(
                    "The two new passwords do not match.");
        }
        accounts.changeOwnPassword(account, currentPassword, newPassword);

        flash.addFlashAttribute("success", "Password changed.");
        return "redirect:/settings";
    }
}
