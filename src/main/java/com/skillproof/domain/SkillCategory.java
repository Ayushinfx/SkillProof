package com.skillproof.domain;

import java.util.Arrays;
import java.util.List;

/**
 * Fixed catalogue of skill categories. Keeping this as an enum rather than a
 * database table means a student can never invent a category, and every
 * verifier scope maps onto a value the application already knows about.
 */
public enum SkillCategory {
    PROGRAMMING_LANGUAGES(SkillGroup.TECHNICAL, "Programming Languages"),
    WEB_DEVELOPMENT(SkillGroup.TECHNICAL, "Web Development"),
    MOBILE_DEVELOPMENT(SkillGroup.TECHNICAL, "Mobile Development"),
    ARTIFICIAL_INTELLIGENCE(SkillGroup.TECHNICAL, "Artificial Intelligence"),
    MACHINE_LEARNING(SkillGroup.TECHNICAL, "Machine Learning"),
    CYBERSECURITY(SkillGroup.TECHNICAL, "Cybersecurity"),
    CLOUD_COMPUTING(SkillGroup.TECHNICAL, "Cloud Computing"),
    DATABASE_MANAGEMENT(SkillGroup.TECHNICAL, "Database Management"),
    DATA_STRUCTURES_ALGORITHMS(SkillGroup.TECHNICAL, "Data Structures and Algorithms"),

    LEADERSHIP(SkillGroup.NON_TECHNICAL, "Leadership"),
    COMMUNICATION(SkillGroup.NON_TECHNICAL, "Communication"),
    PUBLIC_SPEAKING(SkillGroup.NON_TECHNICAL, "Public Speaking"),
    EVENT_MANAGEMENT(SkillGroup.NON_TECHNICAL, "Event Management"),
    TEAM_COLLABORATION(SkillGroup.NON_TECHNICAL, "Team Collaboration"),
    PROBLEM_SOLVING(SkillGroup.NON_TECHNICAL, "Problem Solving"),
    CONTENT_WRITING(SkillGroup.NON_TECHNICAL, "Content Writing"),
    PROJECT_MANAGEMENT(SkillGroup.NON_TECHNICAL, "Project Management");

    private final SkillGroup group;
    private final String label;

    SkillCategory(SkillGroup group, String label) {
        this.group = group;
        this.label = label;
    }

    public SkillGroup getGroup() { return group; }

    public String getLabel() { return label; }

    public static List<SkillCategory> of(SkillGroup group) {
        return Arrays.stream(values()).filter(c -> c.group == group).toList();
    }
}
