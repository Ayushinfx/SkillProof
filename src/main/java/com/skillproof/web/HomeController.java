package com.skillproof.web;

import com.skillproof.domain.EvidenceTier;
import com.skillproof.domain.SkillCategory;
import com.skillproof.domain.SkillGroup;
import com.skillproof.domain.SkillLevel;
import com.skillproof.service.DiscoveryService;
import com.skillproof.service.ScoringService;
import com.skillproof.service.StatsService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

/** The public pages: landing, how it works, the scoring explainer, and errors. */
@Controller
public class HomeController {

    private final StatsService stats;
    private final DiscoveryService discovery;
    private final ScoringService scoring;

    public HomeController(StatsService stats, DiscoveryService discovery, ScoringService scoring) {
        this.stats = stats;
        this.discovery = discovery;
        this.scoring = scoring;
    }

    /**
     * The landing page. The counters and the example profile are read from the
     * database rather than written into the template, so the page cannot
     * advertise activity the platform does not have.
     */
    @GetMapping("/")
    public String landing(Model model) {
        model.addAttribute("stats", stats.platform());

        List<ScoringService.Reputation> top = discovery.overall(3);
        model.addAttribute("topStudents", top);
        model.addAttribute("example", top.isEmpty() ? null : top.get(0));
        return "landing";
    }

    @GetMapping("/how-it-works")
    public String howItWorks(Model model) {
        model.addAttribute("tiers", EvidenceTier.values());
        model.addAttribute("technical", SkillCategory.of(SkillGroup.TECHNICAL));
        model.addAttribute("nonTechnical", SkillCategory.of(SkillGroup.NON_TECHNICAL));
        return "how-it-works";
    }

    /** The scoring model, in full, in public. */
    @GetMapping("/scoring")
    public String scoring(Model model) {
        model.addAttribute("config", scoring.config());
        model.addAttribute("levels", SkillLevel.values());
        model.addAttribute("tiers", EvidenceTier.values());
        model.addAttribute("types", com.skillproof.domain.AchievementType.values());
        return "scoring";
    }

    /**
     * The access-denied page.
     *
     * <p>Mapped to every HTTP method on purpose. Spring Security forwards to
     * this path when it refuses a request, and a forward preserves the original
     * method, so a denied POST arrives here as a POST. Restricting this to GET
     * turned a refusal into a 405 and then a 500 error page, which told the
     * user nothing about what had actually happened.
     */
    @RequestMapping("/denied")
    public String denied(Model model) {
        model.addAttribute("reason",
                "You do not have permission to do that.");
        return "error/denied";
    }
}
