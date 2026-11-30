package com.skillproof.domain;

/**
 * Claimed depth of a skill. The base reputation points per level come from
 * configuration, not from this enum, so the scoring model stays tunable.
 */
public enum SkillLevel {
    BASIC("Basic", "Can use it on guided work"),
    INTERMEDIATE("Intermediate", "Can build independently"),
    ADVANCED("Advanced", "Can design and lead work");

    private final String label;
    private final String hint;

    SkillLevel(String label, String hint) {
        this.label = label;
        this.hint = hint;
    }

    public String getLabel() { return label; }

    public String getHint() { return hint; }
}
