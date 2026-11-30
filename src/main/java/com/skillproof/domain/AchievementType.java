package com.skillproof.domain;

/**
 * The four portfolio sections. One entity carries all of them because they
 * share the same review workflow and the same ownership rules; the type keeps
 * each achievement scored in exactly one category, which is what stops a
 * single accomplishment earning points twice.
 */
public enum AchievementType {
    PROJECT("Project", "Projects", "Something you designed and built"),
    CERTIFICATION("Certification", "Certifications", "A credential issued by an organisation"),
    INTERNSHIP("Internship", "Internships", "Professional work experience"),
    COMPETITION("Competition", "Competitions and achievements", "A contest, hackathon or award");

    private final String label;
    private final String plural;
    private final String hint;

    AchievementType(String label, String plural, String hint) {
        this.label = label;
        this.plural = plural;
        this.hint = hint;
    }

    public String getLabel() { return label; }

    public String getPlural() { return plural; }

    public String getHint() { return hint; }
}
