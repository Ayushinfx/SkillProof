package com.skillproof.service;

import com.skillproof.domain.SkillCategory;
import com.skillproof.domain.Student;
import com.skillproof.repo.SkillRepository;
import com.skillproof.repo.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Search, filtering and leaderboards.
 *
 * <p>Every figure returned here is computed from the database through
 * {@link ScoringService}. There are no stored ranks and no fixtures, so a
 * leaderboard always reflects what has actually been verified.
 */
@Service
public class DiscoveryService {

    /** A board of students, with the reason it exists written next to it. */
    public record Board(
            String title,
            String basis,
            SkillCategory category,
            List<ScoringService.Ranked> rows) {

        public boolean isEmpty() {
            return rows.isEmpty();
        }
    }

    /** A student in the discover list, with just enough to decide to click. */
    public record Card(
            Student student,
            int reputation,
            long verifiedSkills,
            long verifiedAchievements,
            String topDomain) {
    }

    /** The domains promoted as named boards, in the order they are shown. */
    private static final List<SkillCategory> FEATURED_BOARDS = List.of(
            SkillCategory.PROGRAMMING_LANGUAGES,
            SkillCategory.WEB_DEVELOPMENT,
            SkillCategory.ARTIFICIAL_INTELLIGENCE,
            SkillCategory.MACHINE_LEARNING,
            SkillCategory.CYBERSECURITY,
            SkillCategory.LEADERSHIP);

    private final StudentRepository students;
    private final SkillRepository skills;
    private final ScoringService scoring;

    public DiscoveryService(StudentRepository students,
                            SkillRepository skills,
                            ScoringService scoring) {
        this.students = students;
        this.skills = skills;
        this.scoring = scoring;
    }

    /* ---------------------------------------------------------- discover */

    @Transactional(readOnly = true)
    public List<Card> discover(String query, String college, String department,
                               SkillCategory category, boolean verifiedOnly) {

        List<Student> matches = students.search(
                nullToEmpty(query), nullToEmpty(college), nullToEmpty(department));

        List<Card> cards = new ArrayList<>();
        for (Student student : matches) {
            if (category != null && student.skillsIn(category.getGroup()).stream()
                    .noneMatch(s -> s.getCategory() == category)) {
                continue;
            }
            ScoringService.Reputation reputation = scoring.reputationOf(student);
            if (verifiedOnly && reputation.verifiedSkills() == 0) {
                continue;
            }
            ScoringService.DomainScore top = reputation.topDomain();
            cards.add(new Card(student, reputation.total(),
                    reputation.verifiedSkills(), reputation.verifiedAchievements(),
                    top == null ? null : top.category().getLabel()));
        }

        cards.sort(Comparator.comparingInt(Card::reputation).reversed()
                .thenComparing(c -> c.student().getName()));
        return cards;
    }

    @Transactional(readOnly = true)
    public List<String> colleges() {
        return students.findColleges();
    }

    @Transactional(readOnly = true)
    public List<String> departments() {
        return students.findDepartments();
    }

    /* ------------------------------------------------------ leaderboards */

    /**
     * The named domain boards. Each carries the basis of its ranking, because a
     * number without its basis is the thing this project exists to argue
     * against.
     */
    @Transactional(readOnly = true)
    public List<Board> featuredBoards(int rowsPerBoard) {
        List<Board> boards = new ArrayList<>();
        for (SkillCategory category : FEATURED_BOARDS) {
            List<ScoringService.Ranked> rows = scoring.rankByCategory(category).stream()
                    .limit(rowsPerBoard)
                    .toList();
            boards.add(new Board(titleFor(category),
                    "Reputation earned from verified " + category.getLabel().toLowerCase()
                    + " skills",
                    category, rows));
        }
        return boards;
    }

    @Transactional(readOnly = true)
    public Board boardFor(SkillCategory category, int limit) {
        return new Board(titleFor(category),
                "Reputation earned from verified " + category.getLabel().toLowerCase() + " skills",
                category,
                scoring.rankByCategory(category).stream().limit(limit).toList());
    }

    @Transactional(readOnly = true)
    public Board boardForSkillName(String skillName, int limit) {
        return new Board("Top in " + skillName,
                "Reputation earned from this one verified skill",
                null,
                scoring.rankBySkillName(skillName).stream().limit(limit).toList());
    }

    /** Skill names worth offering as a board, commonest first. */
    @Transactional(readOnly = true)
    public List<String> popularVerifiedSkills(int limit) {
        return skills.topVerifiedSkillNames().stream()
                .map(row -> (String) row[0])
                .limit(limit)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ScoringService.Reputation> overall(int limit) {
        return scoring.rankOverall(limit);
    }

    /** The friendly name for a domain board. */
    private static String titleFor(SkillCategory category) {
        return switch (category) {
            case PROGRAMMING_LANGUAGES -> "Top programmers";
            case WEB_DEVELOPMENT -> "Top web developers";
            case MOBILE_DEVELOPMENT -> "Top mobile developers";
            case ARTIFICIAL_INTELLIGENCE -> "Top AI students";
            case MACHINE_LEARNING -> "Top machine learning students";
            case CYBERSECURITY -> "Top security students";
            case CLOUD_COMPUTING -> "Top cloud students";
            case DATABASE_MANAGEMENT -> "Top database students";
            case DATA_STRUCTURES_ALGORITHMS -> "Top problem solvers";
            case LEADERSHIP -> "Top student leaders";
            case COMMUNICATION -> "Top communicators";
            case PUBLIC_SPEAKING -> "Top speakers";
            case EVENT_MANAGEMENT -> "Top event organisers";
            case TEAM_COLLABORATION -> "Top collaborators";
            case PROBLEM_SOLVING -> "Top problem solvers";
            case CONTENT_WRITING -> "Top writers";
            case PROJECT_MANAGEMENT -> "Top project managers";
        };
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
