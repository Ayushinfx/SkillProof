package com.skillproof.web;

import com.skillproof.domain.*;
import com.skillproof.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A student managing their own skill claims.
 *
 * <p>Every method takes the owning portfolio from the authenticated principal
 * and never from the request, so there is no student id a user could change to
 * operate on somebody else records. The service then checks that the record
 * really does belong to that portfolio before it writes.
 */
@Controller
@RequestMapping("/skills")
public class SkillController {

    private final AccountService accounts;
    private final SkillService skills;
    private final ScoringService scoring;
    private final VerificationService verification;

    public SkillController(AccountService accounts,
                           SkillService skills,
                           ScoringService scoring,
                           VerificationService verification) {
        this.accounts = accounts;
        this.skills = skills;
        this.scoring = scoring;
        this.verification = verification;
    }

    @GetMapping
    public String list(org.springframework.security.core.Authentication auth, Model model) {
        Student student = accounts.requireStudent(auth);

        List<Skill> mine = skills.of(student);

        // Strength is computed per skill so the page can show the arithmetic
        // beside each claim rather than a bare number.
        Map<Long, ScoringService.SkillStrength> strengths = new LinkedHashMap<>();
        Map<Long, String> nextSteps = new LinkedHashMap<>();
        for (Skill skill : mine) {
            ScoringService.SkillStrength strength = scoring.strengthOf(skill);
            strengths.put(skill.getId(), strength);
            nextSteps.put(skill.getId(), scoring.nextStep(strength));
        }

        model.addAttribute("skills", mine);
        model.addAttribute("strengths", strengths);
        model.addAttribute("nextSteps", nextSteps);
        model.addAttribute("technical", SkillCategory.of(SkillGroup.TECHNICAL));
        model.addAttribute("nonTechnical", SkillCategory.of(SkillGroup.NON_TECHNICAL));
        model.addAttribute("levels", SkillLevel.values());
        model.addAttribute("reputation", scoring.reputationOf(student));
        return "student/skills";
    }

    @PostMapping
    public String add(org.springframework.security.core.Authentication auth,
                      @RequestParam String name,
                      @RequestParam SkillCategory category,
                      @RequestParam SkillLevel level,
                      RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        Skill created = skills.add(student, name, category, level);

        flash.addFlashAttribute("success",
                created.getName() + " added. It earns nothing until a reviewer verifies it, "
                + "so attach evidence next.");
        return "redirect:/skills";
    }

    @PostMapping("/{id}")
    public String update(org.springframework.security.core.Authentication auth,
                         @PathVariable Long id,
                         @RequestParam(required = false) SkillCategory category,
                         @RequestParam(required = false) SkillLevel level,
                         RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        skills.update(student, id, category, level);
        flash.addFlashAttribute("success", "Skill updated.");
        return "redirect:/skills";
    }

    @PostMapping("/{id}/delete")
    public String delete(org.springframework.security.core.Authentication auth,
                         @PathVariable Long id,
                         RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        skills.remove(student, id);
        flash.addFlashAttribute("success", "Skill removed.");
        return "redirect:/skills";
    }

    /** Opens a review request. The status change itself happens in the service. */
    @PostMapping("/{id}/submit")
    public String submitForVerification(org.springframework.security.core.Authentication auth,
                                        @PathVariable Long id,
                                        @RequestParam(required = false) String note,
                                        RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        verification.submitSkill(student, id, note);
        flash.addFlashAttribute("success",
                "Sent for review. A verifier assigned to that category will assess your evidence.");
        return "redirect:/skills";
    }

    /** The full, line-by-line breakdown behind one skill score. */
    @GetMapping("/{id}/breakdown")
    public String breakdown(org.springframework.security.core.Authentication auth,
                            @PathVariable Long id,
                            Model model) {
        Student student = accounts.requireStudent(auth);
        Skill skill = skills.owned(student, id);

        ScoringService.SkillStrength strength = scoring.strengthOf(skill);
        model.addAttribute("skill", skill);
        model.addAttribute("strength", strength);
        model.addAttribute("nextStep", scoring.nextStep(strength));
        model.addAttribute("config", scoring.config());
        model.addAttribute("history", new ArrayList<>(verification.requestsOf(student).stream()
                .filter(r -> r.getSubjectType() == SubjectType.SKILL)
                .filter(r -> r.getSkill() != null && r.getSkill().getId().equals(id))
                .toList()));
        return "student/skill-breakdown";
    }
}
