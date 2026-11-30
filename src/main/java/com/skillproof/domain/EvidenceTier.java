package com.skillproof.domain;

/**
 * How trustworthy a piece of evidence is. The tier is assigned by a reviewer,
 * never by the student who submitted it, and its weight is what stops a
 * self-reported link from counting the same as an issuer-verified document.
 */
public enum EvidenceTier {
    SELF("Self-reported", 0.05, "The student says so, nobody has checked it"),
    ENDORSED("Endorsed", 0.40, "A credible person vouched for it"),
    ISSUER("Issuer verified", 0.80, "Confirmed against the issuing organisation"),
    AUTO("Independently verified", 1.00, "Confirmed from a primary source such as a repository");

    private final String label;
    private final double weight;
    private final String hint;

    EvidenceTier(String label, double weight, String hint) {
        this.label = label;
        this.weight = weight;
        this.hint = hint;
    }

    public String getLabel() { return label; }

    public double getWeight() { return weight; }

    public String getHint() { return hint; }

    /** Only these two tiers count as proof for the purposes of verification. */
    public boolean isVerified() { return this == ISSUER || this == AUTO; }

    /** Tiers a reviewer is allowed to assign when approving a submission. */
    public static EvidenceTier[] assignableOnApproval() {
        return new EvidenceTier[] { ISSUER, AUTO };
    }
}
