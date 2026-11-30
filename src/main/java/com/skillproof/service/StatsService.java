package com.skillproof.service;

import com.skillproof.domain.*;
import com.skillproof.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Figures for the student dashboard and the administration overview.
 *
 * <p>Everything here is counted from the database at the moment it is asked
 * for. No figure on any dashboard in this application is a constant, which is
 * the whole point of showing them.
 */
@Service
public class StatsService {

    /** One bar in a distribution chart. */
    public record Slice(String label, long value, long max) {

        /** Width as a percentage, for the bar in the template. */
        public int percent() {
            return max <= 0 ? 0 : (int) Math.round(100.0 * value / max);
        }
    }

    /** One point in the reputation growth series. */
    public record GrowthPoint(String label, int total, int percentOfMax) {
    }

    /** Everything the student dashboard shows. */
    public record Dashboard(
            ScoringService.Reputation reputation,
            int profileCompleteness,
            String completenessHint,
            long totalSkills,
            long verifiedSkills,
            long pendingSkills,
            long unverifiedSkills,
            long rejectedSkills,
            long totalAchievements,
            long verifiedAchievements,
            long evidenceCount,
            long endorsementsReceived,
            long openRequests,
            List<Slice> categoryDistribution,
            List<GrowthPoint> growth,
            List<Endorsement> recentEndorsements,
            List<VerificationRequest> recentRequests) {
    }

    /** Everything the administration overview shows. */
    public record PlatformStats(
            long accounts,
            long studentAccounts,
            long verifierAccounts,
            long adminAccounts,
            long suspendedAccounts,
            long students,
            long skills,
            long verifiedSkills,
            long pendingSkills,
            long achievements,
            long verifiedAchievements,
            long evidence,
            long evidenceWithFiles,
            long endorsements,
            long openRequests,
            long decisions,
            long openReports,
            List<Slice> categoryDistribution) {

        /** Share of reviews that have been closed, as a percentage. */
        public int reviewThroughput() {
            long submitted = decisions + openRequests;
            return submitted == 0 ? 0 : (int) Math.round(100.0 * decisions / submitted);
        }
    }

    private final AccountRepository accounts;
    private final StudentRepository students;
    private final SkillRepository skills;
    private final AchievementRepository achievements;
    private final EvidenceRepository evidence;
    private final EndorsementRepository endorsements;
    private final VerificationRequestRepository requests;
    private final VerificationDecisionRepository decisions;
    private final ScoringService scoring;
    private final ProfileService profiles;
    private final VerificationService verification;

    public StatsService(AccountRepository accounts,
                        StudentRepository students,
                        SkillRepository skills,
                        AchievementRepository achievements,
                        EvidenceRepository evidence,
                        EndorsementRepository endorsements,
                        VerificationRequestRepository requests,
                        VerificationDecisionRepository decisions,
                        ScoringService scoring,
                        ProfileService profiles,
                        VerificationService verification) {
        this.accounts = accounts;
        this.students = students;
        this.skills = skills;
        this.achievements = achievements;
        this.evidence = evidence;
        this.endorsements = endorsements;
        this.requests = requests;
        this.decisions = decisions;
        this.scoring = scoring;
        this.profiles = profiles;
        this.verification = verification;
    }

    /* -------------------------------------------------------- dashboard */

    @Transactional(readOnly = true)
    public Dashboard dashboardFor(Student student) {
        ScoringService.Reputation reputation = scoring.reputationOf(student);

        Map<VerificationStatus, Long> skillsByStatus = new EnumMap<>(VerificationStatus.class);
        for (VerificationStatus status : VerificationStatus.values()) {
            skillsByStatus.put(status, student.getSkills().stream()
                    .filter(s -> s.getStatus() == status)
                    .count());
        }

        List<VerificationRequest> history = verification.requestsOf(student);

        return new Dashboard(
                reputation,
                profiles.completeness(student),
                profiles.completenessHint(student),
                student.getSkills().size(),
                skillsByStatus.get(VerificationStatus.VERIFIED),
                skillsByStatus.get(VerificationStatus.PENDING),
                skillsByStatus.get(VerificationStatus.UNVERIFIED),
                skillsByStatus.get(VerificationStatus.REJECTED),
                student.getAchievements().size(),
                student.verifiedAchievementCount(),
                evidence.countByStudent(student),
                endorsements.findForStudent(student).size(),
                history.stream().filter(VerificationRequest::isOpen).count(),
                studentCategoryDistribution(student),
                growthOf(student),
                endorsements.findForStudent(student).stream().limit(5).toList(),
                history.stream().limit(5).toList());
    }

    /** How a student spreads across skill categories. */
    private List<Slice> studentCategoryDistribution(Student student) {
        Map<SkillCategory, Long> counts = new EnumMap<>(SkillCategory.class);
        for (Skill skill : student.getSkills()) {
            counts.merge(skill.getCategory(), 1L, Long::sum);
        }
        long max = counts.values().stream().mapToLong(Long::longValue).max().orElse(0);

        return counts.entrySet().stream()
                .sorted(Map.Entry.<SkillCategory, Long>comparingByValue().reversed())
                .map(e -> new Slice(e.getKey().getLabel(), e.getValue(), max))
                .toList();
    }

    /**
     * The reputation growth series. Snapshots are taken when a verification
     * closes, so a flat line means nothing has been verified lately rather
     * than that the chart is broken.
     */
    private List<GrowthPoint> growthOf(Student student) {
        List<ReputationSnapshot> series = scoring.growthOf(student);
        if (series.isEmpty()) {
            return List.of();
        }
        int max = series.stream().mapToInt(ReputationSnapshot::getTotal).max().orElse(0);

        List<GrowthPoint> points = new ArrayList<>();
        for (ReputationSnapshot snapshot : series) {
            int percent = max == 0 ? 0 : (int) Math.round(100.0 * snapshot.getTotal() / max);
            points.add(new GrowthPoint(
                    snapshot.getCapturedOn().format(
                            java.time.format.DateTimeFormatter.ofPattern("d MMM")),
                    snapshot.getTotal(), percent));
        }
        return points;
    }

    /* ------------------------------------------------------- platform */

    @Transactional(readOnly = true)
    public PlatformStats platform() {
        List<Object[]> byCategory = skills.verifiedCountByCategory();
        long max = byCategory.stream()
                .mapToLong(row -> (Long) row[1])
                .max()
                .orElse(0);
        List<Slice> distribution = byCategory.stream()
                .map(row -> new Slice(((SkillCategory) row[0]).getLabel(), (Long) row[1], max))
                .toList();

        return new PlatformStats(
                accounts.count(),
                accounts.countByRole(Role.STUDENT),
                accounts.countByRole(Role.VERIFIER),
                accounts.countByRole(Role.ADMIN),
                accounts.findAll().stream().filter(a -> !a.isActive()).count(),
                students.count(),
                skills.count(),
                skills.countByStatus(VerificationStatus.VERIFIED),
                skills.countByStatus(VerificationStatus.PENDING),
                achievements.count(),
                achievements.countByStatus(VerificationStatus.VERIFIED),
                evidence.count(),
                evidence.countWithFiles(),
                endorsements.count(),
                requests.countByStatus(VerificationStatus.PENDING),
                decisions.count(),
                profiles.openReportCount(),
                distribution);
    }
}
