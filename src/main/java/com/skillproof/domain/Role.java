package com.skillproof.domain;

/** Platform roles. Only an administrator may grant VERIFIER or ADMIN. */
public enum Role {
    STUDENT("Student"),
    VERIFIER("Verifier"),
    ADMIN("Administrator");

    private final String label;

    Role(String label) { this.label = label; }

    public String getLabel() { return label; }

    /** Authority name used by Spring Security. */
    public String authority() { return "ROLE_" + name(); }

    public boolean canReview() { return this == VERIFIER || this == ADMIN; }
}
