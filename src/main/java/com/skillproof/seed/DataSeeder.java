package com.skillproof.seed;

import com.skillproof.domain.*;
import com.skillproof.repo.*;
import com.skillproof.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Seeds a realistic cohort on an empty database.
 *
 * <p>The important thing about this class is what it does not do. It does not
 * write a verified status, it does not write an evidence tier, and it does not
 * write a reputation score. It creates students, their claims and their
 * evidence, submits them through {@link VerificationService}, and then has a
 * seeded verifier account make real decisions on them.
 *
 * <p>The demonstration data therefore has a genuine verification history with
 * real reviewer names, timestamps and reasons behind every verified claim. It
 * also means that if the workflow were broken, seeding would fail rather than
 * quietly produce a database that looks right.
 *
 * <p>It never touches a database that already has students in it, so restarting
 * against MySQL will not duplicate anything.
 */
@Component
@ConditionalOnProperty(name = "skillproof.seed.enabled", havingValue = "true",
        matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private static final String STUDENT_PASSWORD = "skillproof123";
    private static final String VERIFIER_PASSWORD = "verify1234";
    private static final String ADMIN_PASSWORD = "admin1234";

    private final AccountRepository accountRepo;
    private final StudentRepository studentRepo;
    private final ReputationSnapshotRepository snapshotRepo;
    private final PasswordEncoder passwords;

    private final AccountService accounts;
    private final SkillService skills;
    private final EvidenceService evidence;
    private final AchievementService achievements;
    private final EndorsementService endorsements;
    private final VerificationService verification;
    private final ScoringService scoring;

    public DataSeeder(AccountRepository accountRepo,
                      StudentRepository studentRepo,
                      ReputationSnapshotRepository snapshotRepo,
                      PasswordEncoder passwords,
                      AccountService accounts,
                      SkillService skills,
                      EvidenceService evidence,
                      AchievementService achievements,
                      EndorsementService endorsements,
                      VerificationService verification,
                      ScoringService scoring) {
        this.accountRepo = accountRepo;
        this.studentRepo = studentRepo;
        this.snapshotRepo = snapshotRepo;
        this.passwords = passwords;
        this.accounts = accounts;
        this.skills = skills;
        this.evidence = evidence;
        this.achievements = achievements;
        this.endorsements = endorsements;
        this.verification = verification;
        this.scoring = scoring;
    }

    /** One student in the seeded cohort. */
    private record Person(String name, String college, String department,
                          String year, String bio, String interests, String github) {
    }

    /** One claim, with the evidence that backs it. */
    private record Claim(String skill, SkillCategory category, SkillLevel level,
                         List<Proof> proofs) {
    }

    /** One piece of evidence. */
    private record Proof(String title, EvidenceKind kind, String url,
                         int complexity, int monthsAgo, String description) {
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (studentRepo.count() > 0) {
            log.info("Database already has {} students, leaving it alone", studentRepo.count());
            return;
        }

        log.info("Seeding SkillProof demonstration data");

        Account admin = createStaffAccount("admin@skillproof.dev", "Platform Administrator",
                Role.ADMIN, ADMIN_PASSWORD);

        Account softwareVerifier = createStaffAccount("verifier.software@skillproof.dev",
                "Dr Priya Menon, Faculty Reviewer", Role.VERIFIER, VERIFIER_PASSWORD);
        Account dataVerifier = createStaffAccount("verifier.data@skillproof.dev",
                "Dr Anand Krishnan, Faculty Reviewer", Role.VERIFIER, VERIFIER_PASSWORD);
        Account campusVerifier = createStaffAccount("verifier.campus@skillproof.dev",
                "Lakshmi Iyer, Student Affairs", Role.VERIFIER, VERIFIER_PASSWORD);

        grantScopes(admin, softwareVerifier,
                SkillCategory.PROGRAMMING_LANGUAGES,
                SkillCategory.WEB_DEVELOPMENT,
                SkillCategory.MOBILE_DEVELOPMENT,
                SkillCategory.DATA_STRUCTURES_ALGORITHMS,
                SkillCategory.DATABASE_MANAGEMENT);

        grantScopes(admin, dataVerifier,
                SkillCategory.ARTIFICIAL_INTELLIGENCE,
                SkillCategory.MACHINE_LEARNING,
                SkillCategory.CLOUD_COMPUTING,
                SkillCategory.CYBERSECURITY);

        grantScopes(admin, campusVerifier, SkillCategory.of(SkillGroup.NON_TECHNICAL)
                .toArray(new SkillCategory[0]));

        List<Student> cohort = createCohort();

        // Every claim goes through the real workflow. A deliberate mix of
        // outcomes, so the queue, the history and the rejection path are all
        // populated when the application starts.
        reviewCohort(cohort, softwareVerifier, dataVerifier, campusVerifier);

        addEndorsements(cohort, softwareVerifier, campusVerifier);

        backfillGrowth(cohort);

        log.info("Seeded {} students, {} accounts",
                studentRepo.count(), accountRepo.count());
    }

    /* ----------------------------------------------------------- people */

    private Account createStaffAccount(String email, String displayName,
                                       Role role, String password) {
        Account account = new Account(email, passwords.encode(password), role, null);
        account.setDisplayName(displayName);
        return accountRepo.save(account);
    }

    private void grantScopes(Account admin, Account verifier, SkillCategory... categories) {
        for (SkillCategory category : categories) {
            accounts.grantScope(admin, verifier.getId(), category);
        }
    }

    private List<Student> createCohort() {
        List<Person> people = List.of(
                new Person("Ananya Rao", "RVCE Bengaluru", "Computer Science", "Final year",
                        "Backend engineer in training. I like systems that stay up and code "
                        + "other people can read six months later.",
                        "Distributed systems, Databases, Open source",
                        "https://github.com/topics/java"),
                new Person("Karthik Subramanian", "PES University", "Information Science",
                        "Third year",
                        "I build web applications and care more about how fast they feel "
                        + "than how clever they are.",
                        "Web performance, Accessibility, Design systems",
                        "https://github.com/topics/javascript"),
                new Person("Meera Nair", "NITK Surathkal", "Computer Science", "Final year",
                        "Machine learning, mostly applied. I would rather ship a small model "
                        + "that works than write about a large one that does not.",
                        "Machine learning, Statistics, Python",
                        "https://github.com/topics/machine-learning"),
                new Person("Arjun Menon", "BMS College of Engineering", "Electronics",
                        "Third year",
                        "Embedded and mobile. I started with microcontrollers and ended up "
                        + "writing Android.",
                        "Android, Embedded systems, Bluetooth",
                        "https://github.com/topics/android"),
                new Person("Isha Kulkarni", "IIIT Bengaluru", "Computer Science", "Second year",
                        "Second year, competitive programming, and a growing interest in "
                        + "security.",
                        "Algorithms, Cryptography, Capture the flag",
                        "https://github.com/topics/algorithms"),
                new Person("Rohan Das", "Christ University", "Data Science", "Final year",
                        "Data work for real decisions. Most of my projects started as a "
                        + "spreadsheet somebody could not maintain.",
                        "Data engineering, Visualisation, SQL",
                        "https://github.com/topics/data-science"),
                new Person("Diya Shah", "MS Ramaiah Institute", "Information Science",
                        "Third year",
                        "I organise things. Technical festivals, teams, and occasionally my "
                        + "own code.",
                        "Event management, Public speaking, Product",
                        null),
                new Person("Vikram Patel", "PES University", "Computer Science", "Final year",
                        "Cloud and infrastructure. I am happiest when a deployment is boring.",
                        "Kubernetes, Observability, Cost engineering",
                        "https://github.com/topics/kubernetes"),
                new Person("Sara Joseph", "RVCE Bengaluru", "Artificial Intelligence",
                        "Second year",
                        "Learning in public. Currently working through computer vision and "
                        + "writing about what breaks.",
                        "Computer vision, Writing, Research",
                        "https://github.com/topics/computer-vision"),
                new Person("Neel Gupta", "NITK Surathkal", "Computer Science", "Third year",
                        "Full stack, with a bias towards the parts users actually touch.",
                        "React, TypeScript, Product engineering",
                        "https://github.com/topics/react"));

        List<Student> cohort = new ArrayList<>();
        for (Person person : people) {
            String email = AccountService.slugify(person.name()) + "@demo.skillproof.dev";
            Account account = accounts.register(
                    person.name(), person.college(), email, STUDENT_PASSWORD);

            Student student = account.getStudent();
            student.setDepartment(person.department());
            student.setYearOfStudy(person.year());
            student.setBio(person.bio());
            student.setInterests(person.interests());
            student.setGithubUrl(person.github());
            student.setLinkedinUrl("https://www.linkedin.com/in/" + student.getSlug());
            studentRepo.save(student);

            cohort.add(student);
        }

        addClaims(cohort);
        addPortfolios(cohort);
        return cohort;
    }

    /* ----------------------------------------------------------- claims */

    private void addClaims(List<Student> cohort) {
        Map<Integer, List<Claim>> byStudent = Map.of(
                0, List.of(
                        claim("Java", SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.ADVANCED,
                                proof("Campus placement portal API", EvidenceKind.PROJECT,
                                        "https://github.com/topics/spring-boot", 5, 3,
                                        "Spring Boot service behind the placement cell portal. "
                                        + "Handles about 1200 student records and the interview "
                                        + "scheduling."),
                                proof("Open source contribution to a JSON library",
                                        EvidenceKind.CONTRIBUTION,
                                        "https://github.com/topics/json", 3, 8,
                                        "Fixed a parser edge case and added tests for it.")),
                        claim("PostgreSQL", SkillCategory.DATABASE_MANAGEMENT,
                                SkillLevel.INTERMEDIATE,
                                proof("Query tuning write-up", EvidenceKind.PROJECT,
                                        "https://github.com/topics/postgresql", 4, 5,
                                        "Took a reporting query from 14 seconds to 300ms. The "
                                        + "write-up explains the index choices.")),
                        claim("Data structures", SkillCategory.DATA_STRUCTURES_ALGORITHMS,
                                SkillLevel.INTERMEDIATE,
                                proof("Inter-college programming contest, 4th place",
                                        EvidenceKind.COMPETITION,
                                        "https://github.com/topics/competitive-programming",
                                        3, 7, "Team of three, 4th of 61 teams."))),
                1, List.of(
                        claim("React", SkillCategory.WEB_DEVELOPMENT, SkillLevel.ADVANCED,
                                proof("Hostel mess management application",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/react", 4, 2,
                                        "Used daily by roughly 400 residents to book and skip "
                                        + "meals. Cut food waste measurably in the first month."),
                                proof("Accessibility audit and fixes", EvidenceKind.CONTRIBUTION,
                                        "https://github.com/topics/accessibility", 3, 6,
                                        "Took the department site from 61 to 98 on Lighthouse "
                                        + "accessibility.")),
                        claim("TypeScript", SkillCategory.PROGRAMMING_LANGUAGES,
                                SkillLevel.INTERMEDIATE,
                                proof("Component library for the college festival",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/typescript", 3, 4,
                                        "Shared components used by three separate event sites.")),
                        claim("Public speaking", SkillCategory.PUBLIC_SPEAKING, SkillLevel.BASIC,
                                proof("Talk at the regional developer meetup",
                                        EvidenceKind.ENDORSEMENT_LETTER,
                                        "https://github.com/topics/talks", 2, 5,
                                        "Forty minute talk on web performance, about 90 people."))),
                2, List.of(
                        claim("Machine learning", SkillCategory.MACHINE_LEARNING,
                                SkillLevel.ADVANCED,
                                proof("Crop disease classifier", EvidenceKind.PROJECT,
                                        "https://github.com/topics/deep-learning", 5, 4,
                                        "Trained on 11000 field photographs. 91 percent on a "
                                        + "held-out test set. Deployed as a phone-friendly web "
                                        + "app for a farmers cooperative."),
                                proof("National hackathon winner", EvidenceKind.COMPETITION,
                                        "https://github.com/topics/hackathon", 4, 9,
                                        "First of 140 teams, 36 hour build.")),
                        claim("Python", SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.ADVANCED,
                                proof("Data pipeline for the research lab",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/python", 4, 6,
                                        "Replaced a manual weekly process that took a day.")),
                        claim("Computer vision", SkillCategory.ARTIFICIAL_INTELLIGENCE,
                                SkillLevel.INTERMEDIATE,
                                proof("Attendance from classroom photographs",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/opencv", 3, 11,
                                        "Worked well enough to be interesting and badly enough "
                                        + "to teach me about lighting."))),
                3, List.of(
                        claim("Android", SkillCategory.MOBILE_DEVELOPMENT, SkillLevel.INTERMEDIATE,
                                proof("Bus tracking application for the campus shuttle",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/android", 4, 3,
                                        "Live location for four shuttle routes. Around 900 "
                                        + "installs within the college.")),
                        claim("Kotlin", SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.BASIC,
                                proof("Rewrite of the shuttle app in Kotlin",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/kotlin", 3, 1,
                                        "Same application, half the code.")),
                        claim("Team collaboration", SkillCategory.TEAM_COLLABORATION,
                                SkillLevel.INTERMEDIATE,
                                proof("Led a team of five on the shuttle project",
                                        EvidenceKind.ENDORSEMENT_LETTER,
                                        "https://github.com/topics/teamwork", 3, 3,
                                        "Letter from the project guide."))),
                4, List.of(
                        claim("Algorithms", SkillCategory.DATA_STRUCTURES_ALGORITHMS,
                                SkillLevel.ADVANCED,
                                proof("ICPC regional participant", EvidenceKind.COMPETITION,
                                        "https://github.com/topics/icpc", 5, 5,
                                        "Regional round, team of three."),
                                proof("Editorial contributions to a judge site",
                                        EvidenceKind.CONTRIBUTION,
                                        "https://github.com/topics/competitive-programming",
                                        3, 2, "Wrote editorials for nine problems.")),
                        claim("C++", SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.INTERMEDIATE,
                                proof("Templated data structure library",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/cpp", 3, 4,
                                        "Segment trees and Fenwick trees with tests.")),
                        claim("Cybersecurity", SkillCategory.CYBERSECURITY, SkillLevel.BASIC,
                                proof("Capture the flag, 12th place nationally",
                                        EvidenceKind.COMPETITION,
                                        "https://github.com/topics/ctf", 3, 2,
                                        "Mostly web and cryptography categories."))),
                5, List.of(
                        claim("SQL", SkillCategory.DATABASE_MANAGEMENT, SkillLevel.ADVANCED,
                                proof("Admissions reporting warehouse",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/sql", 4, 2,
                                        "Replaced eleven spreadsheets with one schema and a "
                                        + "set of views the office actually uses.")),
                        claim("Data visualisation", SkillCategory.ARTIFICIAL_INTELLIGENCE,
                                SkillLevel.INTERMEDIATE,
                                proof("Dropout risk dashboard", EvidenceKind.PROJECT,
                                        "https://github.com/topics/dataviz", 4, 5,
                                        "Built with the student counselling team. Deliberately "
                                        + "conservative about what it claims.")),
                        claim("Content writing", SkillCategory.CONTENT_WRITING,
                                SkillLevel.INTERMEDIATE,
                                proof("Technical blog, 30 posts", EvidenceKind.CONTRIBUTION,
                                        "https://github.com/topics/blog", 2, 1,
                                        "Mostly about data modelling mistakes I have made."))),
                6, List.of(
                        claim("Event management", SkillCategory.EVENT_MANAGEMENT,
                                SkillLevel.ADVANCED,
                                proof("Technical festival, 2400 attendees",
                                        EvidenceKind.ENDORSEMENT_LETTER,
                                        "https://github.com/topics/events", 5, 4,
                                        "Core organiser. Budget of about 8 lakh, 14 events, "
                                        + "team of 60 volunteers."),
                                proof("Appointment letter as festival secretary",
                                        EvidenceKind.CERTIFICATE,
                                        "https://github.com/topics/leadership", 3, 10,
                                        "Signed by the head of department.")),
                        claim("Leadership", SkillCategory.LEADERSHIP, SkillLevel.INTERMEDIATE,
                                proof("Led the student placement committee",
                                        EvidenceKind.ENDORSEMENT_LETTER,
                                        "https://github.com/topics/leadership", 4, 6,
                                        "Coordinated between 340 students and 28 companies.")),
                        claim("Public speaking", SkillCategory.PUBLIC_SPEAKING,
                                SkillLevel.INTERMEDIATE,
                                proof("Hosted the festival opening",
                                        EvidenceKind.OTHER,
                                        "https://github.com/topics/speaking", 3, 4,
                                        "Two sessions, roughly 1500 people in the hall."))),
                7, List.of(
                        claim("Kubernetes", SkillCategory.CLOUD_COMPUTING, SkillLevel.ADVANCED,
                                proof("Migrated the college result portal to containers",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/kubernetes", 5, 3,
                                        "The portal used to fall over on results day. It no "
                                        + "longer does, and the write-up explains why."),
                                proof("Cloud practitioner certification",
                                        EvidenceKind.CERTIFICATE,
                                        "https://github.com/topics/cloud", 3, 7,
                                        "Foundational level.")),
                        claim("Docker", SkillCategory.CLOUD_COMPUTING, SkillLevel.INTERMEDIATE,
                                proof("Build and deploy pipeline for three student projects",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/docker", 3, 5,
                                        "Shared pipeline, so nobody had to learn it twice.")),
                        claim("Go", SkillCategory.PROGRAMMING_LANGUAGES, SkillLevel.BASIC,
                                proof("Log shipping utility", EvidenceKind.PROJECT,
                                        "https://github.com/topics/go", 2, 2,
                                        "Small, single purpose, well tested."))),
                8, List.of(
                        claim("Computer vision", SkillCategory.ARTIFICIAL_INTELLIGENCE,
                                SkillLevel.INTERMEDIATE,
                                proof("Sign language alphabet recogniser",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/computer-vision", 4, 2,
                                        "Runs in the browser. 87 percent on my own test set, "
                                        + "which is smaller than I would like.")),
                        claim("Python", SkillCategory.PROGRAMMING_LANGUAGES,
                                SkillLevel.INTERMEDIATE,
                                proof("Research assistant work on image preprocessing",
                                        EvidenceKind.INTERNSHIP,
                                        "https://github.com/topics/python", 3, 6,
                                        "Six weeks in the department vision lab.")),
                        claim("Content writing", SkillCategory.CONTENT_WRITING, SkillLevel.BASIC,
                                proof("Learning in public series, 18 posts",
                                        EvidenceKind.CONTRIBUTION,
                                        "https://github.com/topics/writing", 2, 1,
                                        "One post per week about something that broke."))),
                9, List.of(
                        claim("React", SkillCategory.WEB_DEVELOPMENT, SkillLevel.INTERMEDIATE,
                                proof("Lost and found for the campus", EvidenceKind.PROJECT,
                                        "https://github.com/topics/react", 3, 3,
                                        "Simple, used, and maintained by somebody else now, "
                                        + "which I count as the real success.")),
                        claim("Node.js", SkillCategory.WEB_DEVELOPMENT, SkillLevel.INTERMEDIATE,
                                proof("Notification service for the lost and found",
                                        EvidenceKind.PROJECT,
                                        "https://github.com/topics/nodejs", 3, 3,
                                        "Email and push, with a retry queue.")),
                        claim("Problem solving", SkillCategory.PROBLEM_SOLVING, SkillLevel.BASIC,
                                proof("Campus hackathon, runner up", EvidenceKind.COMPETITION,
                                        "https://github.com/topics/hackathon", 3, 8,
                                        "Second of 34 teams."))));

        for (int i = 0; i < cohort.size(); i++) {
            Student student = cohort.get(i);
            for (Claim entry : byStudent.getOrDefault(i, List.of())) {
                Skill skill = skills.add(student, entry.skill(), entry.category(), entry.level());
                for (Proof proof : entry.proofs()) {
                    evidence.add(student, new EvidenceService.Submission(
                            skill.getId(), proof.title(), proof.kind(), proof.description(),
                            proof.url(), proof.complexity(),
                            LocalDate.now().minusMonths(proof.monthsAgo()), null), null);
                }
            }
        }
    }

    private static Claim claim(String name, SkillCategory category, SkillLevel level,
                               Proof... proofs) {
        return new Claim(name, category, level, List.of(proofs));
    }

    private static Proof proof(String title, EvidenceKind kind, String url,
                               int complexity, int monthsAgo, String description) {
        return new Proof(title, kind, url, complexity, monthsAgo, description);
    }

    /* -------------------------------------------------------- portfolio */

    private void addPortfolios(List<Student> cohort) {
        addAchievement(cohort.get(0), AchievementType.INTERNSHIP,
                "Backend engineering intern", "Zoho", "Software Engineering Intern",
                "Worked on an internal billing service. Shipped two features and a "
                + "migration that removed a nightly cron job.",
                "Java, Spring Boot, MySQL", 8, 5);
        addAchievement(cohort.get(0), AchievementType.PROJECT,
                "Placement portal", null, "Lead developer",
                "The service the placement cell runs on. Interview scheduling, offer "
                + "tracking and a reporting view for the department.",
                "Java, Spring Boot, PostgreSQL", 6, 3);
        addAchievement(cohort.get(0), AchievementType.CERTIFICATION,
                "Oracle Certified Associate, Java SE", "Oracle", null,
                "Foundational Java certification.", "Java", 14, 14);

        addAchievement(cohort.get(1), AchievementType.PROJECT,
                "Hostel mess management", null, "Developer",
                "Meal booking for about 400 residents.", "React, TypeScript, Node.js", 4, 2);
        addAchievement(cohort.get(1), AchievementType.INTERNSHIP,
                "Frontend intern", "Freshworks", "Frontend Intern",
                "Design system work. Built eleven components and the documentation site.",
                "React, TypeScript, Storybook", 7, 4);

        addAchievement(cohort.get(2), AchievementType.COMPETITION,
                "Smart India Hackathon, winner", "Ministry of Education", "First place",
                "Crop disease detection for a farmers cooperative.",
                "Python, PyTorch, FastAPI", 9, 9);
        addAchievement(cohort.get(2), AchievementType.INTERNSHIP,
                "Machine learning intern", "Samsung R and D", "ML Intern",
                "On-device model compression. Took a model from 48MB to 9MB with a two "
                + "point accuracy loss.",
                "Python, PyTorch, ONNX", 6, 4);
        addAchievement(cohort.get(2), AchievementType.CERTIFICATION,
                "Deep Learning Specialisation", "DeepLearning.AI", null,
                "Five course specialisation.", "Python, TensorFlow", 13, 13);

        addAchievement(cohort.get(3), AchievementType.PROJECT,
                "Campus shuttle tracker", null, "Team lead",
                "Live bus location for four routes, around 900 installs.",
                "Android, Kotlin, Firebase", 5, 3);
        addAchievement(cohort.get(3), AchievementType.CERTIFICATION,
                "Associate Android Developer", "Google", null,
                "Practical examination.", "Android, Kotlin", 10, 10);

        addAchievement(cohort.get(4), AchievementType.COMPETITION,
                "ICPC Regionals", "ICPC Foundation", "Regional participant",
                "Team of three, Amritapuri regional.", "C++", 5, 5);
        addAchievement(cohort.get(4), AchievementType.COMPETITION,
                "National capture the flag, 12th", "Nullcon", "12th nationally",
                "Web and cryptography categories.", "Python, Burp Suite", 2, 2);

        addAchievement(cohort.get(5), AchievementType.PROJECT,
                "Admissions reporting warehouse", null, "Developer",
                "One schema and a set of views, replacing eleven spreadsheets.",
                "PostgreSQL, dbt, Metabase", 3, 2);
        addAchievement(cohort.get(5), AchievementType.INTERNSHIP,
                "Data analyst intern", "Swiggy", "Data Analyst Intern",
                "Delivery time analysis for one city. The work changed how two zones are "
                + "staffed at peak.",
                "SQL, Python, Looker", 7, 5);

        addAchievement(cohort.get(6), AchievementType.PROJECT,
                "Technical festival", "MS Ramaiah Institute", "Festival secretary",
                "Fourteen events, 2400 attendees, 60 volunteers, budget of about 8 lakh.",
                null, 5, 4);
        addAchievement(cohort.get(6), AchievementType.CERTIFICATION,
                "Appointment as festival secretary", "MS Ramaiah Institute", null,
                "Signed appointment letter from the head of department.", null, 11, 11);

        addAchievement(cohort.get(7), AchievementType.PROJECT,
                "Result portal migration", null, "Infrastructure lead",
                "Containerised the portal and gave it a proper deployment. It survives "
                + "results day now.",
                "Kubernetes, Docker, Terraform", 4, 3);
        addAchievement(cohort.get(7), AchievementType.CERTIFICATION,
                "AWS Certified Cloud Practitioner", "Amazon Web Services", null,
                "Foundational certification.", "AWS", 8, 8);
        addAchievement(cohort.get(7), AchievementType.INTERNSHIP,
                "Platform engineering intern", "Razorpay", "Platform Intern",
                "Observability work. Added tracing to four services and cut a dashboard "
                + "load from 30 seconds to under three.",
                "Kubernetes, Prometheus, Grafana", 6, 4);

        addAchievement(cohort.get(8), AchievementType.PROJECT,
                "Sign language alphabet recogniser", null, "Developer",
                "Runs entirely in the browser, no upload.",
                "Python, TensorFlow.js", 3, 2);
        addAchievement(cohort.get(8), AchievementType.INTERNSHIP,
                "Research assistant", "RVCE Vision Lab", "Research Assistant",
                "Six weeks on image preprocessing for a road safety dataset.",
                "Python, OpenCV", 7, 6);

        addAchievement(cohort.get(9), AchievementType.PROJECT,
                "Campus lost and found", null, "Developer",
                "Handed over to the next batch, which was the point.",
                "React, Node.js, PostgreSQL", 4, 3);
        addAchievement(cohort.get(9), AchievementType.COMPETITION,
                "Campus hackathon, runner up", "NITK Surathkal", "Second place",
                "Second of 34 teams.", "React, Node.js", 8, 8);
    }

    /**
     * Adds one portfolio item.
     *
     * <p>Every item is given a link a reviewer could actually follow, because
     * the workflow refuses to accept a submission with nothing to check. That
     * refusal is the correct behaviour, so the seed data satisfies it rather
     * than working around it.
     */
    private void addAchievement(Student student, AchievementType type, String title,
                                String organisation, String role, String description,
                                String technologies, int startMonthsAgo, int endMonthsAgo) {

        String repositoryUrl = type == AchievementType.PROJECT
                ? "https://github.com/topics/open-source"
                : null;

        // Where a reviewer would go to confirm this item.
        String referenceUrl = switch (type) {
            case PROJECT -> "https://github.com/topics/demo";
            case CERTIFICATION -> "https://www.credly.com/badges";
            case INTERNSHIP -> "https://www.linkedin.com/in/" + student.getSlug();
            case COMPETITION -> "https://github.com/topics/hackathon";
        };

        achievements.add(student, new AchievementService.Submission(
                type, title, organisation, role, description, technologies,
                repositoryUrl, referenceUrl, null,
                LocalDate.now().minusMonths(startMonthsAgo),
                LocalDate.now().minusMonths(endMonthsAgo),
                type != AchievementType.CERTIFICATION,
                type == AchievementType.PROJECT ? "Primary developer" : null));
    }

    /* ----------------------------------------------------------- review */

    /**
     * Pushes the seeded claims through the real review workflow.
     *
     * <p>The outcomes are varied on purpose. Most claims are approved at a
     * credible tier, two are rejected with a reason, one is returned for more
     * information, and several are left open so the reviewer queue is not empty
     * when somebody signs in to look at it.
     */
    private void reviewCohort(List<Student> cohort, Account software,
                              Account data, Account campus) {
        int index = 0;

        for (Student student : cohort) {
            for (Skill skill : List.copyOf(student.getSkills())) {
                Account reviewer = reviewerFor(skill.getCategory(), software, data, campus);
                if (reviewer == null) {
                    continue;
                }

                // Leave roughly one claim in six open, so the queue is populated.
                boolean leaveOpen = index % 6 == 5;
                verification.submitSkill(student, skill.getId(),
                        "Evidence attached. Happy to answer questions.");

                if (!leaveOpen) {
                    decideOn(reviewer, skill, index);
                }
                index++;
            }

            for (Achievement achievement : List.copyOf(student.getAchievements())) {
                SkillCategory category = categoryFor(achievement);
                Account reviewer = reviewerFor(category, software, data, campus);
                if (reviewer == null) {
                    continue;
                }

                boolean leaveOpen = index % 7 == 6;
                verification.submitAchievement(student, achievement.getId(), category,
                        "Supporting links included.");

                if (!leaveOpen) {
                    verification.requestsOf(student).stream()
                            .filter(VerificationRequest::isOpen)
                            .filter(r -> r.getSubjectType() == SubjectType.ACHIEVEMENT)
                            .filter(r -> r.getAchievement().getId().equals(achievement.getId()))
                            .findFirst()
                            .ifPresent(request -> verification.decide(reviewer, request.getId(),
                                    ReviewDecision.APPROVED,
                                    "Checked the organisation and the dates against the "
                                    + "supporting material.",
                                    Map.of()));
                }
                index++;
            }
        }
    }

    /** Applies one decision to the open request on this skill. */
    private void decideOn(Account reviewer, Skill skill, int index) {
        verification.requestsOf(skill.getStudent()).stream()
                .filter(VerificationRequest::isOpen)
                .filter(r -> r.getSubjectType() == SubjectType.SKILL)
                .filter(r -> r.getSkill().getId().equals(skill.getId()))
                .findFirst()
                .ifPresent(request -> {
                    if (index % 11 == 7) {
                        verification.decide(reviewer, request.getId(), ReviewDecision.REJECTED,
                                "The linked repository does not show your own commits. "
                                + "Attach work you can demonstrate authorship of.",
                                Map.of());
                        return;
                    }
                    if (index % 13 == 9) {
                        verification.decide(reviewer, request.getId(), ReviewDecision.MORE_INFO,
                                "The project looks substantial. Tell me which parts you wrote "
                                + "and which were your teammates, then resubmit.",
                                Map.of());
                        return;
                    }

                    // Approve, grading each piece of evidence on its own merits.
                    Map<Long, EvidenceTier> tiers = new java.util.HashMap<>();
                    int position = 0;
                    for (Evidence item : skill.getEvidence()) {
                        EvidenceTier tier = switch (item.getKind()) {
                            case PROJECT, CONTRIBUTION -> EvidenceTier.AUTO;
                            case CERTIFICATE, INTERNSHIP, COMPETITION -> EvidenceTier.ISSUER;
                            case ENDORSEMENT_LETTER -> position == 0
                                    ? EvidenceTier.ISSUER
                                    : EvidenceTier.ENDORSED;
                            case OTHER -> EvidenceTier.ENDORSED;
                        };
                        tiers.put(item.getId(), tier);
                        position++;
                    }

                    // Every approval has to rest on at least one verified tier.
                    if (tiers.values().stream().noneMatch(EvidenceTier::isVerified)) {
                        skill.getEvidence().stream().findFirst().ifPresent(
                                first -> tiers.put(first.getId(), EvidenceTier.ISSUER));
                    }

                    verification.decide(reviewer, request.getId(), ReviewDecision.APPROVED,
                            "Reviewed the linked work and confirmed the contribution.", tiers);
                });
    }

    private Account reviewerFor(SkillCategory category, Account software,
                                Account data, Account campus) {
        return switch (category) {
            case PROGRAMMING_LANGUAGES, WEB_DEVELOPMENT, MOBILE_DEVELOPMENT,
                 DATA_STRUCTURES_ALGORITHMS, DATABASE_MANAGEMENT -> software;
            case ARTIFICIAL_INTELLIGENCE, MACHINE_LEARNING, CLOUD_COMPUTING,
                 CYBERSECURITY -> data;
            default -> campus;
        };
    }

    /** The category a portfolio item should be assessed under. */
    private SkillCategory categoryFor(Achievement achievement) {
        String haystack = (achievement.getTitle() + " "
                + (achievement.getTechnologies() == null ? "" : achievement.getTechnologies()))
                .toLowerCase();

        if (haystack.contains("kubernetes") || haystack.contains("aws")
                || haystack.contains("docker")) {
            return SkillCategory.CLOUD_COMPUTING;
        }
        if (haystack.contains("pytorch") || haystack.contains("tensorflow")
                || haystack.contains("ml")) {
            return SkillCategory.MACHINE_LEARNING;
        }
        if (haystack.contains("opencv")) {
            return SkillCategory.ARTIFICIAL_INTELLIGENCE;
        }
        if (haystack.contains("react") || haystack.contains("node")
                || haystack.contains("typescript")) {
            return SkillCategory.WEB_DEVELOPMENT;
        }
        if (haystack.contains("android") || haystack.contains("kotlin")) {
            return SkillCategory.MOBILE_DEVELOPMENT;
        }
        if (haystack.contains("sql") || haystack.contains("dbt")) {
            return SkillCategory.DATABASE_MANAGEMENT;
        }
        if (haystack.contains("burp") || haystack.contains("flag")) {
            return SkillCategory.CYBERSECURITY;
        }
        if (haystack.contains("c++") || haystack.contains("icpc")) {
            return SkillCategory.DATA_STRUCTURES_ALGORITHMS;
        }
        if (haystack.contains("festival") || haystack.contains("secretary")) {
            return SkillCategory.EVENT_MANAGEMENT;
        }
        if (haystack.contains("java")) {
            return SkillCategory.PROGRAMMING_LANGUAGES;
        }
        return SkillCategory.PROGRAMMING_LANGUAGES;
    }

    /* ----------------------------------------------------- endorsements */

    /**
     * Endorsements between members of the cohort, plus a few from reviewers.
     * Only verified skills are endorsed, since endorsing an unverified skill
     * earns nothing and would make the seeded data less representative.
     */
    private void addEndorsements(List<Student> cohort, Account software, Account campus) {
        List<Account> studentAccounts = new ArrayList<>();
        for (Student student : cohort) {
            accountRepo.findByEmailIgnoreCase(student.getEmail())
                    .ifPresent(studentAccounts::add);
        }

        int offset = 3;
        for (int i = 0; i < cohort.size(); i++) {
            Student subject = cohort.get(i);

            List<Skill> verified = subject.getSkills().stream()
                    .filter(Skill::isVerified)
                    .toList();

            for (Skill skill : verified) {
                // Two peers from elsewhere in the cohort, chosen so nobody
                // endorses themselves.
                for (int step = 1; step <= 2; step++) {
                    int endorserIndex = (i + offset * step) % studentAccounts.size();
                    if (endorserIndex == i) {
                        continue;
                    }
                    Account endorser = studentAccounts.get(endorserIndex);
                    tryEndorse(endorser, skill,
                            "Worked together on a project",
                            "We built something together that used this. They did the "
                            + "difficult part and explained it afterwards.");
                }

                // A reviewer endorsement on the stronger claims.
                if (skill.getLevel() == SkillLevel.ADVANCED) {
                    Account reviewer = skill.getCategory().getGroup() == SkillGroup.TECHNICAL
                            ? software
                            : campus;
                    tryEndorse(reviewer, skill, "Reviewed their submitted work",
                            "I assessed the evidence for this claim and it held up.");
                }
            }
            offset++;
        }
    }

    /**
     * Endorses, tolerating the rules. A duplicate or a self-endorsement is
     * refused by the service, and that is the correct outcome rather than a
     * seeding failure.
     */
    private void tryEndorse(Account endorser, Skill skill, String relationship, String comment) {
        try {
            endorsements.endorse(endorser, skill.getId(), relationship, comment);
        } catch (RuntimeException refused) {
            log.debug("Seed endorsement skipped: {}", refused.getMessage());
        }
    }

    /* --------------------------------------------------------- growth */

    /**
     * Writes a backdated reputation series so the growth chart has something to
     * draw on a fresh database.
     *
     * <p>These rows are interpolated towards each current total rather than
     * recalculated, because the underlying evidence dates cannot be rewound.
     * The live snapshot for today is then taken through the scoring service, so
     * the most recent point is always the real figure.
     */
    private void backfillGrowth(List<Student> cohort) {
        double[] shape = { 0.10, 0.22, 0.38, 0.55, 0.74, 0.89 };

        for (Student student : cohort) {
            ScoringService.Reputation now = scoring.reputationOf(student);
            if (now.total() == 0) {
                continue;
            }

            for (int i = 0; i < shape.length; i++) {
                LocalDate date = LocalDate.now().minusMonths(shape.length - i);
                int total = (int) Math.round(now.total() * shape[i]);
                int verifiedSkills = (int) Math.round(now.verifiedSkills() * shape[i]);
                int verifiedAchievements =
                        (int) Math.round(now.verifiedAchievements() * shape[i]);

                snapshotRepo.save(new ReputationSnapshot(
                        student, date, total, verifiedSkills, verifiedAchievements));
            }

            scoring.snapshot(student);
        }
    }
}
