package com.skillproof.config;

import com.skillproof.domain.AchievementType;
import com.skillproof.domain.Role;
import com.skillproof.domain.SkillLevel;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Every number the reputation engine uses, in one place, bound from
 * skillproof.scoring.* in configuration. Nothing in the engine hard codes a
 * weight, so the model can be retuned without touching Java, and the
 * documentation stays true.
 *
 * <p>The defaults are the values proposed in the project specification.
 */
@ConfigurationProperties(prefix = "skillproof.scoring")
public class ScoringProperties {

    /** Bumped whenever a weight changes, so a stored breakdown stays reproducible. */
    private String rulesVersion = "2.0";

    /* ------------------------------------------------ base award per item */

    private int verifiedSkillBasic = 10;
    private int verifiedSkillIntermediate = 20;
    private int verifiedSkillAdvanced = 30;

    private int verifiedProject = 20;
    private int verifiedInternship = 30;
    private int verifiedCertification = 10;
    private int verifiedCompetition = 15;

    private int credibleEndorsement = 5;

    /* --------------------------------------------------------- modifiers */

    /**
     * How much evidence quality may add on top of the base award for a
     * verified skill. At 0.5, a skill with perfect evidence strength earns
     * 1.5 times its base award, and a skill with weak evidence earns close to
     * the base. It is a bonus rather than a penalty, so verification is always
     * worth having.
     */
    private double evidenceQualityWeight = 0.5;

    /** Endorsements beyond this count, on one skill, add nothing. */
    private int endorsementsCountedPerSkill = 3;

    /**
     * Endorsement points may never exceed this share of the points earned from
     * verified work. This is the structural defence against endorsement
     * farming: endorsements can decorate real work, never replace it.
     */
    private double endorsementShareCap = 0.20;

    /** An endorsement from inside the same college counts for less. */
    private double sameCollegeEndorsementFactor = 0.5;

    private double studentEndorserWeight = 0.6;
    private double verifierEndorserWeight = 1.0;
    private double adminEndorserWeight = 1.0;

    /* ------------------------------------------ evidence strength curve */

    /** Months over which a piece of evidence decays by a factor of e. */
    private double recencyDecayMonths = 36.0;

    /** Evidence never decays below this factor, because old proof is still proof. */
    private double recencyFloor = 0.5;

    /** Each further piece of evidence on one skill counts for this much less. */
    private double diminishingFactor = 0.7;

    /** Scale of the saturating curve that maps raw evidence onto 0 to 100. */
    private double strengthScale = 15.0;

    /* ---------------------------------------------------------- lookups */

    public int pointsFor(SkillLevel level) {
        return switch (level) {
            case BASIC -> verifiedSkillBasic;
            case INTERMEDIATE -> verifiedSkillIntermediate;
            case ADVANCED -> verifiedSkillAdvanced;
        };
    }

    public int pointsFor(AchievementType type) {
        return switch (type) {
            case PROJECT -> verifiedProject;
            case INTERNSHIP -> verifiedInternship;
            case CERTIFICATION -> verifiedCertification;
            case COMPETITION -> verifiedCompetition;
        };
    }

    public double endorserWeight(Role role) {
        return switch (role) {
            case STUDENT -> studentEndorserWeight;
            case VERIFIER -> verifierEndorserWeight;
            case ADMIN -> adminEndorserWeight;
        };
    }

    /* -------------------------------------------------------- accessors */

    public String getRulesVersion() { return rulesVersion; }

    public void setRulesVersion(String v) { this.rulesVersion = v; }

    public int getVerifiedSkillBasic() { return verifiedSkillBasic; }

    public void setVerifiedSkillBasic(int v) { this.verifiedSkillBasic = v; }

    public int getVerifiedSkillIntermediate() { return verifiedSkillIntermediate; }

    public void setVerifiedSkillIntermediate(int v) { this.verifiedSkillIntermediate = v; }

    public int getVerifiedSkillAdvanced() { return verifiedSkillAdvanced; }

    public void setVerifiedSkillAdvanced(int v) { this.verifiedSkillAdvanced = v; }

    public int getVerifiedProject() { return verifiedProject; }

    public void setVerifiedProject(int v) { this.verifiedProject = v; }

    public int getVerifiedInternship() { return verifiedInternship; }

    public void setVerifiedInternship(int v) { this.verifiedInternship = v; }

    public int getVerifiedCertification() { return verifiedCertification; }

    public void setVerifiedCertification(int v) { this.verifiedCertification = v; }

    public int getVerifiedCompetition() { return verifiedCompetition; }

    public void setVerifiedCompetition(int v) { this.verifiedCompetition = v; }

    public int getCredibleEndorsement() { return credibleEndorsement; }

    public void setCredibleEndorsement(int v) { this.credibleEndorsement = v; }

    public double getEvidenceQualityWeight() { return evidenceQualityWeight; }

    public void setEvidenceQualityWeight(double v) { this.evidenceQualityWeight = v; }

    public int getEndorsementsCountedPerSkill() { return endorsementsCountedPerSkill; }

    public void setEndorsementsCountedPerSkill(int v) { this.endorsementsCountedPerSkill = v; }

    public double getEndorsementShareCap() { return endorsementShareCap; }

    public void setEndorsementShareCap(double v) { this.endorsementShareCap = v; }

    public double getSameCollegeEndorsementFactor() { return sameCollegeEndorsementFactor; }

    public void setSameCollegeEndorsementFactor(double v) { this.sameCollegeEndorsementFactor = v; }

    public double getStudentEndorserWeight() { return studentEndorserWeight; }

    public void setStudentEndorserWeight(double v) { this.studentEndorserWeight = v; }

    public double getVerifierEndorserWeight() { return verifierEndorserWeight; }

    public void setVerifierEndorserWeight(double v) { this.verifierEndorserWeight = v; }

    public double getAdminEndorserWeight() { return adminEndorserWeight; }

    public void setAdminEndorserWeight(double v) { this.adminEndorserWeight = v; }

    public double getRecencyDecayMonths() { return recencyDecayMonths; }

    public void setRecencyDecayMonths(double v) { this.recencyDecayMonths = v; }

    public double getRecencyFloor() { return recencyFloor; }

    public void setRecencyFloor(double v) { this.recencyFloor = v; }

    public double getDiminishingFactor() { return diminishingFactor; }

    public void setDiminishingFactor(double v) { this.diminishingFactor = v; }

    public double getStrengthScale() { return strengthScale; }

    public void setStrengthScale(double v) { this.strengthScale = v; }
}
