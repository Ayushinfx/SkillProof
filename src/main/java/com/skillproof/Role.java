package com.skillproof;

public enum Role {
    STUDENT, VERIFIER, ADMIN;
    public String getLabel() { return switch (this) { case STUDENT -> "Student"; case VERIFIER -> "Verifier"; case ADMIN -> "Administrator"; }; }
}
