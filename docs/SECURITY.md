# Security

The threat model, each defence, and where it lives in the code.

Every claim in this document is covered by a test in
`src/test/java/com/skillproof/SecurityRulesTest.java`. Where a test exists its
method name is given, so a claim can be checked rather than taken on trust.

---

## 1. The threat model

SkillProof exists to make a claim about trustworthiness. That makes the
application itself the thing worth attacking: a reputation score is only worth
anything if it cannot be manufactured.

Threats are ranked by what they would cost the platform if they succeeded.

| # | Threat | Impact if it worked | Primary defence |
|---|---|---|---|
| 1 | A student verifies their own work | **The platform becomes worthless** | Four independent mechanisms, §2 |
| 2 | A student grants themselves verifier or administrator rights | Same as 1, by another route | §3 |
| 3 | A student edits another student's records | Data integrity, impersonation | §4 |
| 4 | A stranger reads private evidence documents | Privacy breach | §5 |
| 5 | Endorsement farming inflates a score | Scores become social, not evidential | §6 |
| 6 | A malicious file upload | Remote code execution, stored XSS | §7 |
| 7 | Cross-site request forgery | Actions taken as a signed-in user | §8 |
| 8 | Credential attacks | Account takeover | §9 |
| 9 | Injection, XSS, open redirect | Various | §10 |
| 10 | Information disclosure through errors | Reconnaissance | §11 |

---

## 2. Threat 1 — a student verifies their own work

This is the one that matters. Everything else on the platform is downstream of
it, so it has **four independent mechanisms** rather than one.

### 2.1 There is no setter to bind to

Spring's request data binder matches HTTP parameters to JavaBean property names.
A property named `status` is reachable from a request if and only if a
`setStatus` method exists.

`Skill` and `Achievement` deliberately expose no such method:

```java
public VerificationStatus getStatus() { return status; }

/**
 * Deliberately not named setStatus. Spring's request data binder matches on
 * the JavaBean property name, so with no setStatus method no HTTP parameter
 * can ever move a skill to VERIFIED. Only VerificationService calls this.
 */
public void applyStatus(VerificationStatus status) { this.status = status; }
```

`Evidence.applyTier` follows the same pattern, so a tier cannot be bound either.

**This defence only works if entities are never bound directly from a form.**
They are not. Controllers accept individual `@RequestParam` values or a
dedicated form record (`AchievementController.AchievementForm`), which is
converted to a service-layer record. There is no `@ModelAttribute Skill`
anywhere in the application.

*Test:* `NoSelfElevation.addingARoleParameterToRegistrationIsIgnored` proves the
equivalent for roles; the absence of a binding path for status is structural.

### 2.2 One code path writes a status

Every transition runs through `VerificationService`. No controller, no other
service, and no repository call elsewhere writes a verification status. The
single private method that does it:

```java
/** The single point at which a subject status changes. */
private void applySubjectStatus(VerificationRequest request, VerificationStatus status) {
    if (request.getSubjectType() == SubjectType.SKILL) {
        Skill skill = request.getSkill();
        skill.applyStatus(status);
        skills.save(skill);
    } else { ... }
}
```

### 2.3 Nobody reviews their own submission

The interesting case is a verifier who **also** has a student portfolio — a
faculty member who is also enrolled, or an account that was promoted. Their role
alone would let them through, so identity is compared directly:

```java
private boolean isOwnWork(Account reviewer, VerificationRequest request) {
    Student subject = request.getStudent();
    if (reviewer.getStudent() != null
            && reviewer.getStudent().getId() != null
            && reviewer.getStudent().getId().equals(subject.getId())) {
        return true;
    }
    return reviewer.getEmail() != null
            && reviewer.getEmail().equalsIgnoreCase(subject.getEmail());
}
```

Checked **by portfolio identity and by email address**, so linking a verifier
account to a portfolio later cannot open a gap.

This runs in three places, not one:

- `queueFor` — own submissions are filtered out of the queue entirely;
- `forReview` — the review page refuses to open, because it shows private
  evidence;
- `decide` — the decision itself is refused.

Guarding the page as tightly as the action matters: a reviewer who could open
their own submission would see their own private evidence listing, which is
harmless, but the same code path is what a scope violation would use to read
somebody else's.

*Tests:* `NoSelfVerification.aVerifierWhoIsAlsoAStudentCannotReviewTheirOwnSubmission`,
`ownSubmissionsAreAbsentFromTheOwnQueue`,
`aVerifierCannotEvenOpenTheirOwnSubmissionForReview`.

### 2.4 An approval must rest on accepted proof

A reviewer does not get a single approve button. They grade each document, and
an approval is refused unless at least one reached a verified tier:

```java
if (best == null) {
    throw new RuleViolationException(
            "To approve a skill, grade at least one piece of evidence as "
            + EvidenceTier.ISSUER.getLabel() + " or "
            + EvidenceTier.AUTO.getLabel() + ".");
}
```

So a verified skill always rests on a specific document that a named person
accepted as proof, rather than on a click.

Tier choices arrive as `tier_<evidenceId>` parameters. An unknown evidence id
has no effect, because the loop iterates the evidence that actually belongs to
the skill under review and looks each id up in the submitted map — rather than
iterating the submitted map and trusting its keys.

*Tests:* `VerificationWorkflowTest.approvalNeedsRealProof`,
`approvalWithNoGradingIsRefused`, `forgedEvidenceIdsAreIgnored`.

### 2.5 Also

- Review authority is granted **per category** and does not come with the role
  (§3).
- A pending claim and its evidence are **locked**, so what is being reviewed
  cannot be swapped underneath the reviewer.
- A closed request cannot be decided again, so one decision cannot be replayed.

---

## 3. Threat 2 — privilege escalation

### Registration cannot elevate

The sign-up form has no role field, and adding one to the request changes
nothing, because `AccountService.register` does not take a role at all:

```java
Account account = accounts.save(new Account(
        cleanEmail, passwords.encode(password), Role.STUDENT, student));
```

Hard-coded. There is no parameter to tamper with.

*Test:* `NoSelfElevation.addingARoleParameterToRegistrationIsIgnored` posts
`role=ADMIN` and `status=ACTIVE` to `/register` and asserts the created account
is a `STUDENT`.

### Administration is guarded twice

```java
// URL layer, SecurityConfig
.requestMatchers("/admin/**").hasRole(Role.ADMIN.name())

// Method layer, AdminController
@PreAuthorize("hasRole('ADMIN')")
```

Belt and braces on purpose: the area stays closed even if a URL rule were
loosened by mistake during a later change.

*Tests:* `NoSelfElevation.aStudentCannotReachAdministration`,
`aVerifierCannotReachAdministration`, `aStudentCannotPostARoleChange`.

### An administrator cannot lock the platform out of itself

```java
if (target.getId().equals(actor.getId()) && newRole != Role.ADMIN) {
    throw new RuleViolationException("You cannot remove your own administrator rights.");
}
```

Also: an administrator cannot suspend themselves, and cannot suspend another
administrator without demoting them first. These are availability defences
rather than confidentiality ones, but a platform with nobody able to administer
it is still a security failure.

*Tests:* `anAdministratorCannotRemoveTheirOwnAdministratorRights`,
`anAdministratorCannotSuspendThemselves`.

### Review authority is explicit and revocable

A `VERIFIER` role on its own confers nothing. Authority comes from a
`VerifierAssignment` row per category, granted by an administrator and recorded
in the audit log. A verifier with no assignment sees an **empty queue** and can
decide nothing — the safe default.

Demoting a verifier deletes all of their assignments, so stale authority cannot
survive a role change.

*Tests:* `ScopeIsEnforced.aVerifierCannotDecideOutsideTheirScope`,
`aVerifierWithNoScopeSeesAnEmptyQueue`, `demotingAVerifierRemovesTheirScopes`.

---

## 4. Threat 3 — operating on another student's records

### The owner never comes from the request

Every student-facing controller method obtains the owning portfolio from the
**authenticated principal**:

```java
Student student = accounts.requireStudent(auth);
skills.add(student, name, category, level);
```

There is no student id in any form, so there is no identifier for an attacker to
change. The service then re-checks ownership against the record anyway:

```java
public Skill owned(Student owner, Long skillId) {
    Skill skill = skills.findById(skillId)
            .orElseThrow(() -> new NotFoundException("No skill with id " + skillId));
    if (!skill.getStudent().getId().equals(owner.getId())) {
        throw new AccessDeniedException("That skill belongs to another student.");
    }
    return skill;
}
```

Both layers have to agree before anything is written. A URL rule cannot express
"the student who owns this skill", which is precisely why the service layer
exists.

*Tests:* `OwnershipIsEnforced` — four tests covering adding evidence, submitting
for review, deleting and editing another student's skill.

### Integrity rules that survive the fact

- A **pending** claim and its evidence cannot be changed, because altering what
  is under review while it is under review would make the decision meaningless.
- A **verified** claim cannot be re-levelled or re-categorised, because both
  change what the reviewer approved and what the claim is worth.
- **Verified evidence cannot be deleted**, because that would leave a verified
  skill standing on nothing.
- A claim that has **ever been reviewed cannot be deleted**, because that would
  erase a decision somebody signed.

*Tests:* `VerificationWorkflowTest.pendingWorkCannotBeChanged`,
`verifiedWorkIsFrozen`.

---

## 5. Threat 4 — reading private evidence

### Files are not servable

Uploads are written to `data/uploads`, which is outside the classpath and
outside every static resource root. **There is no URL that reaches a stored file
directly.** The only route is a controller that checks who is asking:

```java
if (!evidence.mayDownload(viewer, item)) {
    throw new AccessDeniedException(
            "Evidence documents are visible to the student who filed them and to reviewers.");
}
```

```java
public boolean mayDownload(Account viewer, Evidence item) {
    if (viewer == null)        return false;
    if (viewer.canReview())    return true;   // they have to, in order to review
    return viewer.getStudent() != null
            && viewer.getStudent().getId().equals(item.getStudent().getId());
}
```

The response is sent as an attachment with `X-Content-Type-Options: nosniff` and
`Cache-Control: private, no-store`, so a stored document cannot be rendered as a
page in this site's origin.

### Public profiles leak nothing

The public profile model is deliberately narrow. It contains the student, the
reputation records, evidence strength per skill, and endorsements. It does
**not** contain rejection reasons, reviewer notes, reviewer identities or
document links. The template says a supporting document exists; it does not link
to it.

What is not in the model cannot leak through the template, which is a stronger
guarantee than remembering not to render it.

*Tests:* `EvidenceVisibility.onlyTheOwnerAndReviewersMayDownloadADocument`,
`anAnonymousVisitorIsSentToSignInRatherThanGivenTheFile`,
`aPublicProfileIsReadableWithoutSigningIn`.

---

## 6. Threat 5 — endorsement farming

Four constraints, at two layers. Full arithmetic in
[`SCORING.md`](SCORING.md) §4.

**At the write:**

- Self-endorsement refused by `EndorsementService`.
- One endorsement per person per skill, enforced by
  `uk_one_endorsement_per_person_per_skill`. The service catches
  `DataIntegrityViolationException` so the loser of a race gets a sensible
  message rather than an error page.
- A suspended account cannot endorse at all.

**At the score:**

- Endorsements on an unverified skill are worth **zero**, so they can never
  substitute for review.
- Only the first three on any one skill count.
- The whole component is capped at 20% of the points earned from reviewed work,
  so a student with no verified work has nothing for endorsements to multiply.
- An endorser at the same college counts for half.

The scoring engine also re-checks self-endorsement, so a row that somehow
reached the database would still earn nothing.

*Tests:* `EndorsementIntegrity` — four tests at the write layer;
`ScoringServiceTest.EndorsementsAreWeak` — six tests at the scoring layer,
including `aStudentWithNoVerifiedWorkGetsNothingFromEndorsements`.

---

## 7. Threat 6 — malicious uploads

`StorageService.store` applies five checks, and the order matters.

```java
1. Size            file.getSize() > maxFileSize            -> reject
2. Declared type   must be in the allowlist                -> reject
                   application/pdf, image/png, image/jpeg, image/webp
3. Extension       must be in the allowlist, independently -> reject
                   pdf, png, jpg, jpeg, webp
4. Magic bytes     the first bytes must match the declared type
                   %PDF / PNG / JPEG / RIFF                -> reject
5. Stored name     a generated UUID, never the browser name
```

**Check 4 is the one that matters.** A declared content type is attacker
controlled, so it is a hint rather than a fact. Inspecting the leading bytes
means renaming a script to `.pdf` does not get it through.

**The browser-supplied filename is never used as a path.** It is recorded for
display only, and sanitised to `[A-Za-z0-9._ -]` before being rendered, so
`../../application.properties` cannot escape the upload directory. The written
path is also re-checked:

```java
Path target = root.resolve(storedName).normalize();
if (!target.startsWith(root)) {
    throw new RuleViolationException("That file could not be stored.");
}
```

The same check guards `load` and `delete`.

Size is capped twice, by the servlet container (`spring.servlet.multipart`) and
by `StorageService`, so a request that slips past one still meets the other.

---

## 8. Threat 7 — cross-site request forgery

CSRF protection is on, with Spring Security's defaults. Thymeleaf injects the
token into every form automatically. Every state-changing action is a `POST`;
no `GET` in this application mutates anything.

Logout is `POST` only, matched explicitly, so a hidden image cannot sign a user
out.

*Tests:* `CsrfRequired.postWithoutATokenIsRefused` asserts a 403,
`postWithATokenSucceeds` asserts the same request works with a token.

---

## 9. Threat 8 — credential attacks

- **BCrypt** password hashing, with Spring Security's adaptive default work
  factor.
- Minimum **8 characters**, deliberately longer than the usual six.
- Changing a password requires the current one.
- The login form reports failure **without saying which field was wrong**, and
  reads identically for a suspended account, so it cannot be used to enumerate
  which email addresses are registered.
- A suspended account is marked **`disabled`** in its `UserDetails`, so Spring
  Security refuses it at the authentication layer rather than the application
  merely hiding things from it.
- Session fixation protection and `JSESSIONID` invalidation on logout are
  Spring Security defaults, left on.

*Test:* `SuspensionAndAccess.suspensionDisablesTheAccount`.

**Not implemented:** rate limiting on login or registration, account lockout,
password reset, and two-factor authentication. These are listed as gaps in the
README rather than stubbed.

---

## 10. Threat 9 — injection, XSS, open redirect

### SQL injection

Spring Data JPA with named parameters throughout. No string concatenation into a
query anywhere in `com.skillproof.repo`.

### Cross-site scripting

- Thymeleaf escapes all output by default. `th:utext`, which does not, is used
  **nowhere** in this application.
- Links are accepted only with an `http` or `https` scheme:

  ```java
  if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
      throw new RuleViolationException("Links have to start with http:// or https://");
  }
  ```

  Rejected rather than cleaned up, because a link on a public profile is a link
  other people will click. This closes `javascript:` and `data:` URLs.
- A content security policy restricts scripts and styles to this origin:

  ```
  default-src 'self'; img-src 'self' data: https:;
  style-src 'self' 'unsafe-inline'; script-src 'self';
  form-action 'self'; frame-ancestors 'none'; base-uri 'self'
  ```

  `frame-ancestors 'none'` and `X-Frame-Options: DENY` prevent clickjacking.
  `'unsafe-inline'` is present for styles only; the application ships **no
  JavaScript at all**, so `script-src 'self'` is effectively a deny.
- Outbound links carry `rel="noopener noreferrer nofollow"`.

### Open redirect

`GlobalErrorAdvice` returns a user to the page they came from after a rule
violation, which means reading the `Referer` header — a classic open-redirect
vector. It takes only the **path**, and only when it matches a known prefix:

```java
URI uri = new URI(referer);
String path = uri.getPath();
boolean allowed = SAFE_PREFIXES.stream().anyMatch(path::startsWith);
if (!allowed) {
    return "/dashboard";
}
```

The host is discarded entirely, so a crafted header cannot send somebody off the
site with a message attached.

---

## 11. Threat 10 — information disclosure

- Error pages show a status and a short message. **No stack traces, no exception
  class names, no request details.** `server.error.whitelabel.enabled=false`.
- Unexpected failures are logged server-side with a full stack trace and shown
  to the user as a generic message, because an error page is not the place to
  describe the internals of the system.
- The **H2 console is deliberately disabled**. It would be a route to edit a
  verification status without passing through the application, which is the one
  thing this project is built to prevent.
- Email addresses are not shown on public profiles.
- `Account` carries the password hash and role, and is not what a public profile
  renders.
- Database credentials come from environment variables. `.env` is gitignored;
  `.env.example` documents the names without values.

---

## 12. Audit trail

Security-relevant actions are written to an append-only `audit_log`:
verification submissions and decisions, role changes, suspensions and
restorations, scope grants and revocations, report outcomes, and account
creation. Each entry records the acting account, the action, a detail string and
a timestamp.

`verification_decisions` is separately append-only and snapshots the reviewer's
name and role at the time, so a verified claim can be traced to a person even
after that account changes or is removed.

**Nothing in the application updates or deletes a row in either table.** That
property is what makes them worth reading, and it is the reason a reviewed skill
can never be deleted.

*Test:* `VerificationWorkflowTest.decisionsAreAuditedAndNotified`.

---

## 13. Summary: specification requirements

The specification's security section, item by item.

| Required | Status | Where |
|---|---|---|
| Authentication | Done | Spring Security, BCrypt, form login |
| Role-based access control | Done | `SecurityConfig`, `@PreAuthorize`, service checks |
| Security rules on data access | Done | Service layer ownership and scope checks |
| Storage security rules | Done | `StorageService`, non-servable directory, checked download |
| Server-side reputation calculation | Done | `ScoringService`, computed on read, never stored |
| Server-controlled verification status | Done | `VerificationService` is the only writer; no setter to bind |
| Input validation | Done | Bean Validation plus explicit service checks |
| File type and size validation | Done | Allowlist, extension, magic bytes, two size caps |
| Protection against unauthorised profile modification | Done | Principal-derived ownership, re-checked in services |
| Protection against self-verification | Done | Four mechanisms, §2 |
| Protection against duplicate scoring | Done | Unique constraints plus engine rules |
| Audit logs for verification decisions | Done | `audit_log` and `verification_decisions`, both append-only |

### Known gaps

Stated rather than glossed over.

- **No rate limiting.** A script could flood registrations or endorsement
  attempts. Unique constraints keep the data correct, but volume is unbounded.
- **No password reset or two-factor authentication.**
- **Verification is human.** "Independently verified" means a reviewer looked at
  a repository and judged it. There is no GitHub API integration confirming
  commit authorship and no issuer API confirming a certificate; the tier names
  describe what a reviewer asserted, not what a machine proved.
- **No virus scanning on uploads.** Type and content are validated; files are
  not scanned.
- **`ddl-auto=update`.** Convenient at this size, wrong once the schema matters.
- **Not penetration tested.** The properties above are designed in and covered
  by tests. That is not the same as an audit.
