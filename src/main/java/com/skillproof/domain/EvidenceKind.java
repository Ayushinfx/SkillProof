package com.skillproof.domain;

/** What a piece of evidence actually is. Drives the icon and the review hints. */
public enum EvidenceKind {
    PROJECT("Project", "Repository, source code or a shipped application"),
    CERTIFICATE("Certificate", "Course, exam or training certificate"),
    INTERNSHIP("Internship", "Offer letter, completion letter or employer confirmation"),
    COMPETITION("Competition", "Hackathon, contest or competitive programming result"),
    CONTRIBUTION("Contribution", "Open source contribution, merged pull request or publication"),
    ENDORSEMENT_LETTER("Endorsement letter", "Signed letter or official acknowledgement"),
    OTHER("Other", "Anything else that supports the claim");

    private final String label;
    private final String hint;

    EvidenceKind(String label, String hint) {
        this.label = label;
        this.hint = hint;
    }

    public String getLabel() { return label; }

    public String getHint() { return hint; }
}
