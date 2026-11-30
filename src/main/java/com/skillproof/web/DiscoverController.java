package com.skillproof.web;

import com.skillproof.domain.SkillCategory;
import com.skillproof.domain.SkillGroup;
import com.skillproof.service.DiscoveryService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Finding people, and the leaderboards.
 *
 * <p>Both pages carry the basis of their ranking in the page itself, and the
 * leaderboard deliberately presents several domain boards rather than one
 * overall ranking first, because a single list implies a single ordering of
 * people that the data does not support.
 */
@Controller
public class DiscoverController {

    private static final int ROWS_PER_BOARD = 10;

    private final DiscoveryService discovery;

    public DiscoverController(DiscoveryService discovery) {
        this.discovery = discovery;
    }

    @GetMapping("/discover")
    public String discover(@RequestParam(required = false) String q,
                           @RequestParam(required = false) String college,
                           @RequestParam(required = false) String department,
                           @RequestParam(required = false) SkillCategory category,
                           @RequestParam(defaultValue = "false") boolean verifiedOnly,
                           Model model) {

        model.addAttribute("cards",
                discovery.discover(q, college, department, category, verifiedOnly));

        model.addAttribute("q", q);
        model.addAttribute("selectedCollege", college);
        model.addAttribute("selectedDepartment", department);
        model.addAttribute("selectedCategory", category);
        model.addAttribute("verifiedOnly", verifiedOnly);

        model.addAttribute("colleges", discovery.colleges());
        model.addAttribute("departments", discovery.departments());
        model.addAttribute("technical", SkillCategory.of(SkillGroup.TECHNICAL));
        model.addAttribute("nonTechnical", SkillCategory.of(SkillGroup.NON_TECHNICAL));
        return "discover";
    }

    @GetMapping("/leaderboard")
    public String leaderboard(@RequestParam(required = false) SkillCategory category,
                              @RequestParam(required = false) String skill,
                              Model model) {

        if (skill != null && !skill.isBlank()) {
            model.addAttribute("focused", discovery.boardForSkillName(skill, ROWS_PER_BOARD));
        } else if (category != null) {
            model.addAttribute("focused", discovery.boardFor(category, ROWS_PER_BOARD));
        } else {
            model.addAttribute("boards", discovery.featuredBoards(5));
        }

        model.addAttribute("overall", discovery.overall(ROWS_PER_BOARD));
        model.addAttribute("popularSkills", discovery.popularVerifiedSkills(12));
        model.addAttribute("technical", SkillCategory.of(SkillGroup.TECHNICAL));
        model.addAttribute("nonTechnical", SkillCategory.of(SkillGroup.NON_TECHNICAL));
        model.addAttribute("selectedCategory", category);
        model.addAttribute("selectedSkill", skill);
        return "leaderboard";
    }
}
