package com.skillproof.domain;

/** What a verification request is about. */
public enum SubjectType {
    SKILL("Skill"),
    ACHIEVEMENT("Achievement");

    private final String label;

    SubjectType(String label) { this.label = label; }

    public String getLabel() { return label; }
}
