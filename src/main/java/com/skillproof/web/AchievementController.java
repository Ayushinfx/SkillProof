package com.skillproof.web;

import com.skillproof.domain.*;
import com.skillproof.service.AccountService;
import com.skillproof.service.AchievementService;
import com.skillproof.service.VerificationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Projects, certifications, internships and competition results. */
@Controller
@RequestMapping("/achievements")
public class AchievementController {

    private final AccountService accounts;
    private final AchievementService achievements;
    private final VerificationService verification;
    private final com.skillproof.service.ScoringService scoring;

    public AchievementController(AccountService accounts,
                                 AchievementService achievements,
                                 VerificationService verification,
                                 com.skillproof.service.ScoringService scoring) {
        this.accounts = accounts;
        this.achievements = achievements;
        this.verification = verification;
        this.scoring = scoring;
    }

    @GetMapping
    public String list(Authentication auth,
                       @RequestParam(required = false) AchievementType type,
                       Model model) {
        Student student = accounts.requireStudent(auth);

        // One section per type, so each portfolio section gets its own panel
        // while the records all live in one table.
        //
        // Deliberately a list of sections rather than a map keyed by the enum.
        // Indexing a map with an enum key from a template expression resolved
        // to null, which failed mid-render after the response had already been
        // committed with a 200 — a broken page that still looked healthy to
        // anything checking only the status code.
        List<Section> sections = new ArrayList<>();
        for (AchievementType value : AchievementType.values()) {
            sections.add(new Section(value, achievements.of(student, value)));
        }

        model.addAttribute("sections", sections);
        model.addAttribute("types", AchievementType.values());
        model.addAttribute("selectedType", type == null ? AchievementType.PROJECT : type);
        model.addAttribute("categories", SkillCategory.values());
        model.addAttribute("today", LocalDate.now());

        // The page quotes what each item type is worth. It reads the live
        // scoring configuration rather than repeating the numbers, so the
        // interface cannot drift away from the engine.
        model.addAttribute("config", scoring.config());
        return "student/achievements";
    }

    @PostMapping
    public String add(Authentication auth,
                      @ModelAttribute AchievementForm form,
                      RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        achievements.add(student, form.toSubmission());

        flash.addFlashAttribute("success",
                "Added. Send it for verification so it counts towards your reputation.");
        return "redirect:/achievements";
    }

    @PostMapping("/{id}")
    public String update(Authentication auth,
                         @PathVariable Long id,
                         @ModelAttribute AchievementForm form,
                         RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        achievements.update(student, id, form.toSubmission());
        flash.addFlashAttribute("success", "Updated.");
        return "redirect:/achievements";
    }

    @PostMapping("/{id}/delete")
    public String delete(Authentication auth,
                         @PathVariable Long id,
                         RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        achievements.remove(student, id);
        flash.addFlashAttribute("success", "Removed.");
        return "redirect:/achievements";
    }

    @PostMapping("/{id}/submit")
    public String submit(Authentication auth,
                         @PathVariable Long id,
                         @RequestParam SkillCategory category,
                         @RequestParam(required = false) String note,
                         RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        verification.submitAchievement(student, id, category, note);
        flash.addFlashAttribute("success", "Sent for review.");
        return "redirect:/achievements";
    }

    /** One portfolio section: a type, and the items the student has of it. */
    public record Section(AchievementType type, List<Achievement> items) {

        public boolean isEmpty() {
            return items.isEmpty();
        }

        public int size() {
            return items.size();
        }
    }

    /**
     * Form carrier.
     *
     * <p>Bound from the request rather than binding onto the entity directly.
     * That matters: an entity bound straight from a form would let a crafted
     * request set fields the form does not show, and the verification status is
     * exactly such a field.
     */
    public static class AchievementForm {

        private AchievementType type;
        private String title;
        private String organisation;
        private String roleOrPosition;
        private String description;
        private String technologies;
        private String repositoryUrl;
        private String demoUrl;
        private String imageUrl;

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate startDate;

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate endDate;

        private boolean teamEffort;
        private String contribution;

        public AchievementService.Submission toSubmission() {
            return new AchievementService.Submission(type, title, organisation, roleOrPosition,
                    description, technologies, repositoryUrl, demoUrl, imageUrl,
                    startDate, endDate, teamEffort, contribution);
        }

        public void setType(AchievementType type) { this.type = type; }

        public void setTitle(String title) { this.title = title; }

        public void setOrganisation(String organisation) { this.organisation = organisation; }

        public void setRoleOrPosition(String v) { this.roleOrPosition = v; }

        public void setDescription(String description) { this.description = description; }

        public void setTechnologies(String technologies) { this.technologies = technologies; }

        public void setRepositoryUrl(String repositoryUrl) { this.repositoryUrl = repositoryUrl; }

        public void setDemoUrl(String demoUrl) { this.demoUrl = demoUrl; }

        public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

        public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

        public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

        public void setTeamEffort(boolean teamEffort) { this.teamEffort = teamEffort; }

        public void setContribution(String contribution) { this.contribution = contribution; }

        public AchievementType getType() { return type; }

        public String getTitle() { return title; }

        public String getOrganisation() { return organisation; }

        public String getRoleOrPosition() { return roleOrPosition; }

        public String getDescription() { return description; }

        public String getTechnologies() { return technologies; }

        public String getRepositoryUrl() { return repositoryUrl; }

        public String getDemoUrl() { return demoUrl; }

        public String getImageUrl() { return imageUrl; }

        public LocalDate getStartDate() { return startDate; }

        public LocalDate getEndDate() { return endDate; }

        public boolean isTeamEffort() { return teamEffort; }

        public String getContribution() { return contribution; }
    }
}
