package com.skillproof.domain;

/**
 * Verification state of a skill, an achievement or a piece of evidence.
 * This field is only ever written by the server, inside
 * {@code VerificationService}. Nothing in a web request can set it directly.
 */
public enum VerificationStatus {
    UNVERIFIED("Unverified", "neutral"),
    PENDING("Pending verification", "pending"),
    VERIFIED("Verified", "verified"),
    REJECTED("Rejected", "rejected");

    private final String label;
    private final String tone;

    VerificationStatus(String label, String tone) {
        this.label = label;
        this.tone = tone;
    }

    public String getLabel() { return label; }

    /** Design-system tone name, used to pick the badge colour in templates. */
    public String getTone() { return tone; }

    public boolean isVerified() { return this == VERIFIED; }

    /** A request may only be opened from these states. */
    public boolean isSubmittable() { return this == UNVERIFIED || this == REJECTED; }
}
