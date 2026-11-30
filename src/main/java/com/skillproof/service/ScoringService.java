package com.skillproof.service;

import com.skillproof.config.ScoringProperties;
import com.skillproof.domain.*;
import com.skillproof.repo.ReputationSnapshotRepository;
import com.skillproof.repo.SkillRepository;
import com.skillproof.repo.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The reputation engine.
 *
 * <p>It is a pure, rule based function of what is in the database. It holds no
 * state of its own, it is never handed a number by a browser, and every figure
 * it returns arrives inside a record that also carries the inputs that produced
 * it, so the interface can show the arithmetic rather than only the answer.
 *
 * <p>The model has three parts:
 *
 * <ol>
 *   <li><b>Evidence strength</b>, from 0 to 100, for each skill. Driven by the
 *       tier a reviewer assigned to each piece of evidence, how complex the work
 *       was, and how recent it is, with later items on the same skill counting
 *       for progressively less.</li>
 *   <li><b>Awards</b>. A verified skill earns the base points for its level
 *       plus a bonus proportional to its evidence strength. A verified
 *       achievement earns the points for its type, once.</li>
 *   <li><b>Endorsements</b>, which earn a little, only on skills that are
 *       already verified, and only up to a fixed share of the points earned
 *       from verified work.</li>
 * </ol>
 *
 * <p>Four rules hold without exception, and each one has a test: an unverified
 * skill or achievement earns nothing; nothing is counted twice; rejected work
 * earns nothing; and no browser request can change any of it.
 */
@Service
public class ScoringService {

    /* ------------------------------------------------------------ results */

    /** One piece of evidence, and the arithmetic that turned it into a number. */
    public record EvidenceLine(
            Evidence evidence,
            double tierWeight,
            int complexity,
            double recency,
            double rankFactor,
            double contribution) {

        public String explain() {
            return String.format(
                    "%.2f tier x %d complexity x %.2f recency x %.2f position = %.2f",
                    tierWeight, complexity, recency, rankFactor, contribution);
        }
    }

    /** Evidence strength for one skill, with the lines that produced it. */
    public record SkillStrength(
            Skill skill,
            int strength,
            String confidence,
            double rawScore,
            List<EvidenceLine> lines) {

        public boolean hasEvidence() {
            return !lines.isEmpty();
        }
    }

    /** What one verified skill contributed, and why. */
    public record SkillAward(
            Skill skill,
            int basePoints,
            int strength,
            int qualityBonus,
            int total,
            String confidence) {
    }

    /** What one verified achievement contributed. */
    public record AchievementAward(Achievement achievement, int points) {
    }

    /** The endorsement component, including what the cap removed. */
    public record EndorsementAward(
            int counted,
            int ignoredOverPerSkillLimit,
            int rawPoints,
            int cap,
            int awardedPoints) {

        public boolean wasCapped() {
            return rawPoints > awardedPoints;
        }
    }

    /** Reputation attributable to one skill category. */
    public record DomainScore(SkillCategory category, int points, int verifiedSkills) {
    }

    /** A complete, explainable reputation calculation. */
    public record Reputation(
            Student student,
            int total,
            int skillPoints,
            int achievementPoints,
            int endorsementPoints,
            List<SkillAward> skillAwards,
            List<AchievementAward> achievementAwards,
            EndorsementAward endorsements,
            List<DomainScore> domains,
            long verifiedSkills,
            long verifiedAchievements,
            long pendingItems,
            String rulesVersion) {

        /** Points that came from reviewed work rather than from endorsements. */
        public int verifiedWorkPoints() {
            return skillPoints + achievementPoints;
        }

        public DomainScore topDomain() {
            return domains.isEmpty() ? null : domains.get(0);
        }
    }

    /** A row in a leaderboard. */
    public record Ranked(Student student, int points, int strength, String confidence) {
    }

    /* ------------------------------------------------------ collaborators */

    private final ScoringProperties config;
    private final SkillRepository skills;
    private final StudentRepository students;
    private final ReputationSnapshotRepository snapshots;

    public ScoringService(ScoringProperties config,
                          SkillRepository skills,
                          StudentRepository students,
                          ReputationSnapshotRepository snapshots) {
        this.config = config;
        this.skills = skills;
        this.students = students;
        this.snapshots = snapshots;
    }

    public ScoringProperties config() {
        return config;
    }

    public String rulesVersion() {
        return config.getRulesVersion();
    }

    /* ------------------------------------------------- evidence strength */

    /**
     * Evidence strength for one skill, on a 0 to 100 scale.
     *
     * <p>Each piece of evidence contributes tier x complexity x recency. The
     * pieces are ordered strongest first and each successive one is multiplied
     * by a shrinking factor, so a student cannot climb by filing ten weak
     * links. The running total is finally pushed through a saturating curve,
     * which gives the scale a real ceiling and makes the gap between nothing
     * and something larger than the gap between good and excellent.
     */
    public SkillStrength strengthOf(Skill skill) {
        List<Evidence> items = new ArrayList<>(skill.getEvidence());
        items.sort(Comparator.comparingDouble(this::rawContribution).reversed());

        List<EvidenceLine> lines = new ArrayList<>();
        double raw = 0;
        double rankFactor = 1.0;
        for (Evidence item : items) {
            double tierWeight = item.getTier().getWeight();
            double recency = recencyFactor(item.getCompletedOn());
            double contribution = tierWeight * item.getComplexity() * recency * rankFactor;
            lines.add(new EvidenceLine(item, tierWeight, item.getComplexity(),
                    recency, rankFactor, contribution));
            raw += contribution;
            rankFactor *= config.getDiminishingFactor();
        }

        int strength = (int) Math.round(100 * (1 - Math.exp(-raw / config.getStrengthScale())));
        return new SkillStrength(skill, strength, confidenceOf(skill), raw, lines);
    }

    private double rawContribution(Evidence item) {
        return item.getTier().getWeight() * item.getComplexity()
                * recencyFactor(item.getCompletedOn());
    }

    /**
     * Recency factor. Decays exponentially with age but never below the
     * configured floor, because a three year old verified internship is still
     * a real internship.
     */
    private double recencyFactor(LocalDate completedOn) {
        if (completedOn == null) {
            return config.getRecencyFloor();
        }
        long months = Math.max(0, ChronoUnit.MONTHS.between(completedOn, LocalDate.now()));
        double decayed = Math.exp(-months / config.getRecencyDecayMonths());
        return Math.max(config.getRecencyFloor(), decayed);
    }

    /**
     * How much the platform trusts this skill claim. Kept separate from the
     * score on purpose: a high score built on one piece of evidence is not the
     * same thing as a high score built on several independent ones.
     */
    private String confidenceOf(Skill skill) {
        long verified = skill.getEvidence().stream().filter(Evidence::isVerified).count();
        boolean substantial = skill.getEvidence().stream()
                .anyMatch(e -> e.isVerified() && e.getComplexity() >= 3);
        long endorsements = skill.getEndorsements().size();

        if (verified >= 2 && substantial) {
            return "High";
        }
        if (verified >= 1 || endorsements >= 2) {
            return "Medium";
        }
        return "Low";
    }

    /** The one concrete thing that would most improve this claim. */
    public String nextStep(SkillStrength strength) {
        Skill skill = strength.skill();
        if (skill.getEvidence().isEmpty()) {
            return "Add a piece of evidence, then send the skill for verification.";
        }
        if (skill.getStatus() == VerificationStatus.UNVERIFIED) {
            return "Send this skill for verification. Unverified skills earn no reputation.";
        }
        if (skill.getStatus() == VerificationStatus.PENDING) {
            return "A reviewer has this in their queue.";
        }
        if (skill.getStatus() == VerificationStatus.REJECTED) {
            return "Read the reviewer feedback, strengthen the evidence, then resubmit.";
        }
        return switch (strength.confidence()) {
            case "High" -> "Strong and well evidenced. Keep it current as you do new work.";
            case "Medium" -> "Add a second verified piece of evidence at complexity 3 or above.";
            default -> "Get one piece of evidence verified to lift confidence.";
        };
    }

    /* ------------------------------------------------------- reputation */

    /**
     * The full reputation calculation for one student. Totals are summed from
     * the already rounded component awards, so the breakdown shown on screen
     * adds up exactly to the headline number.
     */
    @Transactional(readOnly = true)
    public Reputation reputationOf(Student student) {
        List<SkillAward> skillAwards = new ArrayList<>();
        Map<SkillCategory, int[]> byCategory = new TreeMap<>();

        for (Skill skill : student.getSkills()) {
            if (!skill.isVerified()) {
                continue;
            }
            SkillStrength strength = strengthOf(skill);
            int base = config.pointsFor(skill.getLevel());
            int bonus = qualityBonus(base, strength.strength());
            int total = base + bonus;

            skillAwards.add(new SkillAward(skill, base, strength.strength(), bonus, total,
                    strength.confidence()));

            int[] bucket = byCategory.computeIfAbsent(skill.getCategory(), k -> new int[2]);
            bucket[0] += total;
            bucket[1] += 1;
        }
        skillAwards.sort(Comparator.comparingInt(SkillAward::total).reversed());

        List<AchievementAward> achievementAwards = new ArrayList<>();
        for (Achievement achievement : student.getAchievements()) {
            if (!achievement.isVerified()) {
                continue;
            }
            achievementAwards.add(
                    new AchievementAward(achievement, config.pointsFor(achievement.getType())));
        }
        achievementAwards.sort(Comparator.comparingInt(AchievementAward::points).reversed());

        int skillPoints = skillAwards.stream().mapToInt(SkillAward::total).sum();
        int achievementPoints = achievementAwards.stream().mapToInt(AchievementAward::points).sum();

        EndorsementAward endorsements = endorsementAward(student, skillPoints + achievementPoints);

        List<DomainScore> domains = byCategory.entrySet().stream()
                .map(e -> new DomainScore(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator.comparingInt(DomainScore::points).reversed())
                .toList();

        long pending = student.getSkills().stream().filter(Skill::isPending).count()
                + student.getAchievements().stream().filter(Achievement::isPending).count();

        int total = skillPoints + achievementPoints + endorsements.awardedPoints();

        return new Reputation(student, total, skillPoints, achievementPoints,
                endorsements.awardedPoints(), skillAwards, achievementAwards, endorsements,
                domains, student.verifiedSkillCount(), student.verifiedAchievementCount(),
                pending, config.getRulesVersion());
    }

    /** The evidence quality bonus on top of a base award. */
    private int qualityBonus(int basePoints, int strength) {
        return (int) Math.round(basePoints * config.getEvidenceQualityWeight() * strength / 100.0);
    }

    /**
     * The endorsement component.
     *
     * <p>Three defences apply at once. Endorsements on a skill that is not
     * verified count for nothing, so endorsements can never stand in for
     * review. Only the first few endorsements on any one skill count, so a
     * crowd of friends cannot lift a single claim indefinitely. And the whole
     * component is capped at a share of the points earned from reviewed work,
     * so a student with no verified work has nothing for endorsements to
     * multiply.
     */
    private EndorsementAward endorsementAward(Student student, int verifiedWorkPoints) {
        double raw = 0;
        int counted = 0;
        int ignored = 0;

        for (Skill skill : student.getSkills()) {
            if (!skill.isVerified()) {
                continue;
            }
            List<Endorsement> ordered = skill.getEndorsements().stream()
                    .filter(e -> !isSelfEndorsement(e, student))
                    .sorted(Comparator.comparingDouble(this::endorsementValue).reversed())
                    .toList();

            int limit = config.getEndorsementsCountedPerSkill();
            for (int i = 0; i < ordered.size(); i++) {
                if (i >= limit) {
                    ignored += ordered.size() - i;
                    break;
                }
                raw += endorsementValue(ordered.get(i));
                counted++;
            }
        }

        int rawPoints = (int) Math.round(raw);
        int cap = (int) Math.floor(verifiedWorkPoints * config.getEndorsementShareCap());
        return new EndorsementAward(counted, ignored, rawPoints, cap, Math.min(rawPoints, cap));
    }

    /**
     * What one endorsement is worth. A reviewer vouching counts more than a
     * fellow student, and someone from the same college counts for less,
     * because mutual endorsement inside one cohort is the easiest kind to
     * arrange.
     */
    private double endorsementValue(Endorsement endorsement) {
        double value = config.getCredibleEndorsement()
                * config.endorserWeight(endorsement.getEndorserRole());
        if (endorsement.isSameCollegeAs(endorsement.getSkill().getStudent())) {
            value *= config.getSameCollegeEndorsementFactor();
        }
        return value;
    }

    /** Belt and braces: the write path already refuses self-endorsement. */
    private boolean isSelfEndorsement(Endorsement endorsement, Student student) {
        Account endorser = endorsement.getEndorser();
        if (endorser == null) {
            return false;
        }
        if (endorser.getStudent() != null
                && endorser.getStudent().getId() != null
                && endorser.getStudent().getId().equals(student.getId())) {
            return true;
        }
        return endorser.getEmail() != null
                && endorser.getEmail().equalsIgnoreCase(student.getEmail());
    }

    /* ----------------------------------------------------- leaderboards */

    /**
     * Students ranked by one named skill, counting only verified claims. An
     * unverified claim is absent from the ranking rather than ranked last,
     * because the platform has no basis for placing it at all.
     */
    @Transactional(readOnly = true)
    public List<Ranked> rankBySkillName(String skillName) {
        if (skillName == null || skillName.isBlank()) {
            return List.of();
        }
        String key = skillName.trim().toLowerCase();

        return skills.findByNormalisedNameAndStatus(key, VerificationStatus.VERIFIED).stream()
                .map(skill -> {
                    SkillStrength strength = strengthOf(skill);
                    int base = config.pointsFor(skill.getLevel());
                    return new Ranked(skill.getStudent(),
                            base + qualityBonus(base, strength.strength()),
                            strength.strength(), strength.confidence());
                })
                .sorted(Comparator.comparingInt(Ranked::points).reversed()
                        .thenComparing(Comparator.comparingInt(Ranked::strength).reversed()))
                .toList();
    }

    /**
     * Students ranked within one domain, by the reputation their verified
     * skills in that category earned.
     */
    @Transactional(readOnly = true)
    public List<Ranked> rankByCategory(SkillCategory category) {
        Map<Long, Ranked> byStudent = new LinkedHashMap<>();

        for (Skill skill : skills.findByCategoryAndStatus(category, VerificationStatus.VERIFIED)) {
            SkillStrength strength = strengthOf(skill);
            int base = config.pointsFor(skill.getLevel());
            int points = base + qualityBonus(base, strength.strength());
            Student student = skill.getStudent();

            Ranked existing = byStudent.get(student.getId());
            if (existing == null) {
                byStudent.put(student.getId(),
                        new Ranked(student, points, strength.strength(), strength.confidence()));
            } else {
                byStudent.put(student.getId(), new Ranked(student,
                        existing.points() + points,
                        Math.max(existing.strength(), strength.strength()),
                        betterConfidence(existing.confidence(), strength.confidence())));
            }
        }

        return byStudent.values().stream()
                .sorted(Comparator.comparingInt(Ranked::points).reversed())
                .toList();
    }

    /** Overall leaderboard, by total reputation. */
    @Transactional(readOnly = true)
    public List<Reputation> rankOverall(int limit) {
        return students.findAll().stream()
                .map(this::reputationOf)
                .filter(r -> r.total() > 0)
                .sorted(Comparator.comparingInt(Reputation::total).reversed())
                .limit(limit)
                .toList();
    }

    private static String betterConfidence(String a, String b) {
        List<String> order = List.of("Low", "Medium", "High");
        return order.indexOf(a) >= order.indexOf(b) ? a : b;
    }

    /* -------------------------------------------------------- snapshots */

    /**
     * Records the reputation of a student as of today, so the dashboard can
     * draw growth over time. One row per student per day: calling this twice in
     * one day updates the existing row rather than inflating the series.
     */
    @Transactional
    public void snapshot(Student student) {
        Reputation reputation = reputationOf(student);
        LocalDate today = LocalDate.now();

        snapshots.findByStudentAndCapturedOn(student, today)
                .ifPresentOrElse(existing -> {
                    existing.setTotal(reputation.total());
                    existing.setVerifiedSkills((int) reputation.verifiedSkills());
                    existing.setVerifiedAchievements((int) reputation.verifiedAchievements());
                    snapshots.save(existing);
                }, () -> snapshots.save(new ReputationSnapshot(student, today,
                        reputation.total(),
                        (int) reputation.verifiedSkills(),
                        (int) reputation.verifiedAchievements())));
    }

    @Transactional(readOnly = true)
    public List<ReputationSnapshot> growthOf(Student student) {
        return snapshots.findByStudentOrderByCapturedOnAsc(student);
    }
}
