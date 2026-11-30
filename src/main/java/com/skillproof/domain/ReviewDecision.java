package com.skillproof.domain;

/** A reviewer's verdict on a verification request. */
public enum ReviewDecision {
    APPROVED("Approved", "verified"),
    REJECTED("Rejected", "rejected"),
    MORE_INFO("More information requested", "pending");

    private final String label;
    private final String tone;

    ReviewDecision(String label, String tone) {
        this.label = label;
        this.tone = tone;
    }

    public String getLabel() { return label; }

    public String getTone() { return tone; }

    /** A rejection or an information request must say why. */
    public boolean requiresReason() { return this == REJECTED || this == MORE_INFO; }
}
