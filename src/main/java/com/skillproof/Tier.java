package com.skillproof;

public enum Tier {
    SELF("Self-reported", 0.05), ENDORSED("Endorsed", 0.4), ISSUER("Issuer verified", 0.8), AUTO("Repository verified", 1.0);
    public final String label; public final double weight;
    Tier(String label, double weight) { this.label = label; this.weight = weight; }
    public String getLabel() { return label; }
    public boolean isVerified() { return this == ISSUER || this == AUTO; }
}
