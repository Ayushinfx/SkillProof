package com.skillproof.service;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import com.skillproof.domain.*;
import com.skillproof.repo.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Registration, identity lookup, and the administrator-only operations on
 * accounts.
 *
 * <p>Two rules in here matter more than the rest. Registration always creates a
 * STUDENT, with the role hard coded rather than read from the request, so there
 * is no parameter a registering user could add to arrive as an administrator.
 * And {@link #changeRole} refuses to let an administrator remove their own
 * administrator rights, which is what stops the platform being locked out of
 * itself by one careless click.
 */
@Service
public class AccountService {

    /** Minimum password length. Deliberately longer than the usual six. */
    public static final int MIN_PASSWORD_LENGTH = 8;

    private final AccountRepository accounts;
    private final StudentRepository students;
    private final VerifierAssignmentRepository assignments;
    private final PasswordEncoder passwords;
    private final AuditService audit;

    public AccountService(AccountRepository accounts,
                          StudentRepository students,
                          VerifierAssignmentRepository assignments,
                          PasswordEncoder passwords,
                          AuditService audit) {
        this.accounts = accounts;
        this.students = students;
        this.assignments = assignments;
        this.passwords = passwords;
        this.audit = audit;
    }

    /* --------------------------------------------------------- identity */

    /** The signed-in account, or empty for an anonymous visitor. */
    @Transactional(readOnly = true)
    public Optional<Account> current(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())) {
            return Optional.empty();
        }
        return accounts.findByEmailIgnoreCase(authentication.getName());
    }

    /** The signed-in account, or a failure. For paths behind authentication. */
    @Transactional(readOnly = true)
    public Account require(Authentication authentication) {
        return current(authentication)
                .orElseThrow(() -> new RuleViolationException("You need to sign in again."));
    }

    /**
     * The portfolio belonging to the signed-in account. Verifiers and
     * administrators have none, so asking for one is a rule violation rather
     * than a missing record.
     */
    @Transactional(readOnly = true)
    public Student requireStudent(Authentication authentication) {
        Account account = require(authentication);
        if (account.getStudent() == null) {
            throw new RuleViolationException(
                    "This area belongs to student accounts. "
                    + account.getRole().getLabel() + " accounts have no portfolio.");
        }
        return account.getStudent();
    }

    @Transactional(readOnly = true)
    public Account byId(Long id) {
        return accounts.findById(id)
                .orElseThrow(() -> new NotFoundException("No account with id " + id));
    }

    /* ----------------------------------------------------- registration */

    /**
     * Creates a student account. The role is not a parameter: every
     * registration produces a STUDENT, and elevation is an administrator action
     * recorded in the audit log.
     */
    @Transactional
    public Account register(String name, String college, String email, String password) {
        String cleanEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        String cleanName = name == null ? "" : name.trim();
        String cleanCollege = college == null ? "" : college.trim();

        if (cleanName.isBlank()) {
            throw new RuleViolationException("Enter your full name.");
        }
        if (cleanCollege.isBlank()) {
            throw new RuleViolationException("Enter your college or university.");
        }
        if (!cleanEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")) {
            throw new RuleViolationException("Enter a valid email address.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new RuleViolationException(
                    "Choose a password of at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (accounts.existsByEmailIgnoreCase(cleanEmail)
                || students.existsByEmailIgnoreCase(cleanEmail)) {
            throw new RuleViolationException("An account already uses that email address.");
        }

        Student student = new Student(cleanName, cleanCollege, cleanEmail);
        student.setSlug(uniqueSlug(cleanName));
        student.setBio("New to SkillProof. Adding my work and sending it for verification.");
        students.save(student);

        Account account = accounts.save(new Account(
                cleanEmail, passwords.encode(password), Role.STUDENT, student));

        audit.record(cleanEmail, AuditService.ACCOUNT_CREATED,
                "Student account registered for " + cleanCollege);
        return account;
    }

    /**
     * A URL-safe, unique profile slug derived from the name, with a numeric
     * suffix only when it has to disambiguate.
     */
    @Transactional(readOnly = true)
    public String uniqueSlug(String name) {
        String base = slugify(name);
        if (base.isBlank()) {
            base = "student";
        }
        if (!students.existsBySlug(base)) {
            return base;
        }
        for (int suffix = 2; suffix < 1000; suffix++) {
            String candidate = base + "-" + suffix;
            if (!students.existsBySlug(candidate)) {
                return candidate;
            }
        }
        return base + "-" + System.currentTimeMillis();
    }

    public static String slugify(String value) {
        if (value == null) {
            return "";
        }
        String normalised = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return normalised.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
    }

    /* --------------------------------------------------- own account */

    @Transactional
    public void changeOwnPassword(Account account, String currentPassword, String newPassword) {
        if (currentPassword == null || !passwords.matches(currentPassword, account.getPassword())) {
            throw new RuleViolationException("That is not your current password.");
        }
        if (newPassword == null || newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new RuleViolationException(
                    "Choose a new password of at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (passwords.matches(newPassword, account.getPassword())) {
            throw new RuleViolationException("That is already your password.");
        }
        account.setPassword(passwords.encode(newPassword));
        accounts.save(account);
    }

    /* --------------------------------------------- administration only */

    @Transactional(readOnly = true)
    public List<Account> all() {
        return accounts.findAll(
                org.springframework.data.domain.Sort.by("createdAt").descending());
    }

    @Transactional(readOnly = true)
    public List<Account> search(String query) {
        if (query == null || query.isBlank()) {
            return all();
        }
        return accounts.search(query.trim());
    }

    @Transactional(readOnly = true)
    public List<Account> verifiers() {
        return accounts.findByRoleOrderByCreatedAtDesc(Role.VERIFIER);
    }

    /**
     * Changes the role of an account. Refuses to demote the acting
     * administrator, so the platform cannot be left with nobody able to
     * administer it by accident.
     */
    @Transactional
    public void changeRole(Account actor, Long targetId, Role newRole) {
        Account target = byId(targetId);

        if (target.getId().equals(actor.getId()) && newRole != Role.ADMIN) {
            throw new RuleViolationException(
                    "You cannot remove your own administrator rights.");
        }
        if (newRole == Role.STUDENT && target.getStudent() == null) {
            throw new RuleViolationException(
                    "That account has no student portfolio, so it cannot become a student.");
        }

        Role previous = target.getRole();
        if (previous == newRole) {
            return;
        }

        target.setRole(newRole);
        accounts.save(target);

        // Review scopes only mean something for a verifier.
        if (newRole != Role.VERIFIER) {
            assignments.deleteByVerifier(target);
        }

        audit.record(actor.getEmail(), AuditService.ROLE_CHANGED,
                target.getEmail() + " changed from " + previous + " to " + newRole);
    }

    @Transactional
    public void setSuspended(Account actor, Long targetId, boolean suspended, String reason) {
        Account target = byId(targetId);

        if (target.getId().equals(actor.getId())) {
            throw new RuleViolationException("You cannot suspend your own account.");
        }
        if (target.getRole() == Role.ADMIN && suspended) {
            throw new RuleViolationException(
                    "Remove administrator rights before suspending that account.");
        }

        target.setStatus(suspended ? AccountStatus.SUSPENDED : AccountStatus.ACTIVE);
        accounts.save(target);

        audit.record(actor.getEmail(),
                suspended ? AuditService.ACCOUNT_SUSPENDED : AuditService.ACCOUNT_RESTORED,
                target.getEmail() + (reason == null || reason.isBlank() ? "" : " - " + reason));
    }

    /* ------------------------------------------------- verifier scopes */

    @Transactional(readOnly = true)
    public List<SkillCategory> scopesOf(Account verifier) {
        if (verifier.getRole() == Role.ADMIN) {
            // Administrators review anything, so their scope is the whole catalogue.
            return List.of(SkillCategory.values());
        }
        return assignments.findByVerifier(verifier).stream()
                .map(VerifierAssignment::getCategory)
                .toList();
    }

    @Transactional
    public void grantScope(Account actor, Long verifierId, SkillCategory category) {
        Account verifier = byId(verifierId);
        if (!verifier.canReview()) {
            throw new RuleViolationException(
                    "Make that account a verifier before granting a review scope.");
        }
        if (assignments.existsByVerifierAndCategory(verifier, category)) {
            return;
        }
        assignments.save(new VerifierAssignment(verifier, category, actor));
        audit.record(actor.getEmail(), AuditService.SCOPE_GRANTED,
                verifier.getEmail() + " may now review " + category.getLabel());
    }

    @Transactional
    public void revokeScope(Account actor, Long verifierId, SkillCategory category) {
        Account verifier = byId(verifierId);
        assignments.deleteByVerifierAndCategory(verifier, category);
        audit.record(actor.getEmail(), AuditService.SCOPE_REVOKED,
                verifier.getEmail() + " may no longer review " + category.getLabel());
    }
}
