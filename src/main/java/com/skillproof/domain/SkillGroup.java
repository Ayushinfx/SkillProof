package com.skillproof.domain;

/** Top level split used for navigation and for category filters. */
public enum SkillGroup {
    TECHNICAL("Technical"),
    NON_TECHNICAL("Non-technical");

    private final String label;

    SkillGroup(String label) { this.label = label; }

    public String getLabel() { return label; }
}
