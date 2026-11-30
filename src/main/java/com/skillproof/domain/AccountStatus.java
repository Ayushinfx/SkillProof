package com.skillproof.domain;

/** Lifecycle of a login account. A suspended account cannot authenticate. */
public enum AccountStatus {
    ACTIVE("Active"),
    SUSPENDED("Suspended");

    private final String label;

    AccountStatus(String label) { this.label = label; }

    public String getLabel() { return label; }
}
