# Architecture

How SkillProof is put together, and why. Read
[`SCORING.md`](SCORING.md) for the reputation model, [`DATABASE.md`](DATABASE.md)
for the schema, and [`SECURITY.md`](SECURITY.md) for the threat model.

---

## 1. The shape of the system

One Spring Boot application, server-rendered with Thymeleaf. One process, one
deployable JAR, no separate frontend build and no external services.

```
                        +---------------------+
                        |      Browser        |
                        +----------+----------+
                                   |
                   HTTPS, session cookie, CSRF token
                                   |
+----------------------------------v----------------------------------+
|                          WEB LAYER                                  |
|                     com.skillproof.web                              |
|                                                                     |
|  HomeController      AuthController       DashboardController        |
|  ProfileController   SkillController      EvidenceController         |
|  AchievementController  EndorsementController                        |
|  VerifyController    DiscoverController   AdminController            |
|                                                                     |
|  GlobalModelAdvice   per-page context from the principal            |
|  GlobalErrorAdvice   rule violations, denials, 404s, failures       |
|                                                                     |
|  Controllers are thin: read the principal, call a service, put the  |
|  result in the model. No business rules. No entity bound from a     |
|  form.                                                              |
+----------------------------------+----------------------------------+
                                   |
+----------------------------------v----------------------------------+
|                        SERVICE LAYER                                |
|                    com.skillproof.service                           |
|                                                                     |
|  AccountService       registration, roles, suspension, scopes       |
|  ProfileService       profile edits, public addresses, reports       |
|  SkillService         skill claims and their edit rules              |
|  EvidenceService      evidence, uploads, download authorisation      |
|  AchievementService   portfolio items                               |
|  EndorsementService   endorsements and the loop guards              |
|  VerificationService  THE ONLY WRITER OF A VERIFICATION STATUS       |
|  ScoringService       the reputation engine, a pure function         |
|  DiscoveryService     search, filters, leaderboards                 |
|  StatsService         dashboard and platform figures                |
|  NotificationService  in-app messages                               |
|  StorageService       file validation and storage                   |
|  AuditService         append-only trail                             |
|                                                                     |
|  Every rule lives here: ownership, state transitions, scope,        |
|  duplicates, self-action guards, scoring.                           |
+----------------------------------+----------------------------------+
                                   |
+----------------------------------v----------------------------------+
|                   REPOSITORIES  (Spring Data JPA)                   |
|                      com.skillproof.repo                            |
|                      13 interfaces, no implementations              |
+----------------------------------+----------------------------------+
                                   |
            +----------------------+----------------------+
            |                                             |
+-----------v------------+                   +------------v------------+
|  H2, in memory         |                   |  Filesystem              |
|  default profile       |                   |  data/uploads            |
|                        |                   |  OUTSIDE the servable    |
|  MySQL                 |                   |  resource roots          |
|  mysql profile         |                   |                          |
+------------------------+                   +--------------------------+
```

### Cross-cutting configuration

| Component | Responsibility |
|---|---|
| `SecurityConfig` | Authentication, the URL layer of authorisation, CSRF, CSP, session handling |
| `AppConfig` | Activates the typed configuration beans |
| `ScoringProperties` | Every number the reputation engine uses |
| `StorageProperties` | Upload directory, size ceiling, allowed types |
| `NotFoundException` / `RuleViolationException` | The two expected failure kinds |

---

## 2. Why this stack

The project specification proposes React with TypeScript and Firebase, and then
says: *"If an existing project repository already uses another suitable stack,
inspect it before making technology changes. Do not unnecessarily replace
working infrastructure."*

The repository already contained a Spring Boot 3.3.5 application with JPA,
Spring Security and a working transparent scoring service. That was inspected
first, and kept. The reasoning:

**The real requirement behind the Firebase section is server-side authority.**
The specification is emphatic about it: *"Never trust frontend-supplied
reputation scores, verification statuses, or administrator privileges"* and
*"Only authorized backend operations should update verification status and
reputation records."* A server-rendered Spring Boot application satisfies this
structurally — the scoring engine runs in a process the client cannot reach, and
a verification status is written by one service method. With Firebase the same
guarantee requires Firestore security rules plus Cloud Functions, which is more
moving parts for the same property.

**Cloud Functions require the paid Blaze plan.** The specification also says
*"Do not introduce paid APIs, external AI services, or complicated integrations
unless they are genuinely required."* Those two instructions conflict, and this
implementation resolves the conflict in favour of the security requirement and
the no-paid-services rule.

**A Firebase implementation could not have been demonstrated as working.**
Firestore rules and Cloud Functions cannot be provisioned or tested without a
live Firebase project and credentials. The specification is explicit that *"the
project must be a working application, not merely a collection of attractive UI
screens"* and *"when a feature cannot be fully implemented, clearly identify it
rather than pretending it works."* Shipping untested rules against a project
that does not exist would have violated both.

**Operational simplicity matters for an evaluation.** One JAR with an embedded
database runs anywhere Java 17 does. There are no credentials to configure and
no services to provision before someone can see it work.

### What was changed from the original repository

| Area | Before | After |
|---|---|---|
| Java version | `pom.xml` demanded 21; only 17 installed, so nothing compiled | Targets 17; Spring Boot 3.3.5 supports it |
| Build | No Maven and no wrapper; the project could not be built | Maven wrapper committed; `./mvnw` works from a clean clone |
| Database | MySQL only, not installed, so the application could not run | H2 by default for zero-setup; MySQL retained as a profile |
| Packages | Eleven classes flat in `com.skillproof` | Layered: `config`, `domain`, `repo`, `service`, `web`, `seed` |
| Code style | Entities and services minified onto single lines | Conventional formatting with explanatory comments |
| Templates | Four files, each minified onto 1 to 9 lines | 26 templates with shared fragments and a CSS design system |
| Domain | 4 entities, 2 enums | 13 entities, 11 enums |
| Workflow | A verifier set a tier directly; no request, no history | Request, per-document grading, three outcomes, immutable decisions |
| Scoring | Good evidence-strength engine, no reputation model | Strength engine retained and extended into a full configurable model |
| Tests | None | 82 |

The original `ScoringService` was genuinely good — tier weight times complexity
times recency, with diminishing returns and confidence bands. That design is
preserved; it became the evidence-strength half of the current model.

---

## 3. Request flow

A representative write, step by step: a student submitting a skill for review.

```
POST /skills/42/submit
  |
  1. SecurityConfig filter chain
  |     - session valid?                       otherwise 302 to /login
  |     - CSRF token present and correct?      otherwise 403
  |     - does /skills/** need authentication? yes, and the user has it
  v
  2. SkillController.submitForVerification
  |     - accounts.requireStudent(auth)
  |       The owning portfolio comes from the AUTHENTICATED PRINCIPAL,
  |       never from the request. There is no student id in the form for
  |       an attacker to change.
  v
  3. VerificationService.submitSkill(owner, skillId, note)
  |     - load the skill by id
  |     - requireOwnership(owner, skill.getStudent())   AccessDenied if not
  |     - does it have evidence?                        RuleViolation if not
  |     - is it already pending or verified?            RuleViolation if so
  |     - is a request already open?                    RuleViolation if so
  |     - save a VerificationRequest  (status PENDING)
  |     - skill.applyStatus(PENDING)
  |     - audit.record(...)
  |     - notify reviewers holding that category scope, excluding the owner
  v
  4. Redirect to /skills with a flash message
```

Two things are worth drawing out.

**The owner always comes from the principal.** Every student-facing service
method takes a `Student` that the controller obtained from the authenticated
session. No controller reads an owner id from a request parameter, so there is
no identifier to tamper with, and the service then re-checks ownership against
the record anyway.

**Authorisation is checked twice, at different granularities.**
`SecurityConfig` can express "this URL needs the verifier role". It cannot
express "the student who owns this skill" or "a reviewer assigned to this
category". The service layer does that. Both have to agree before anything is
written.

### A read: a public profile

```
GET /p/ananya-rao
  |
  1. permitAll, so no authentication required
  v
  2. ProfileController.publicProfile
  |     - profiles.bySlug(slug)                 404 if absent
  |     - accounts.current(auth)                may be empty, anonymous is fine
  |     - scoring.reputationOf(student)         computed now, not stored
  |     - scoring.strengthOf(skill) per skill
  |     - endorsements.mayEndorse(viewer, skill) per skill
  v
  3. templates/profile/public.html
        The model deliberately contains no rejection reasons, no reviewer
        notes and no document links. What is not in the model cannot leak
        through the template.
```

---

## 4. The domain model

Thirteen entities. Full columns and constraints in [`DATABASE.md`](DATABASE.md).

```
    Account  1 --- 0..1  Student
      |                     |
      |                 +---+---+-----------------+
      |                 |       |                 |
      |              Skill  Achievement   ReputationSnapshot
      |                 |       ^
      |          +------+-----+ |
      |          |            | |
      |      Evidence --------+ |   (optional: evidence cites an achievement)
      |          |              |
      |      Endorsement        |
      |                         |
      +--- VerifierAssignment   |
      |                         |
      +--- Notification         |
      |                         |
      +--- ProfileReport        |
      |                         |
      |    VerificationRequest -+   (exactly one of skill / achievement)
      |          |
      +--- VerificationDecision
```

### Decisions worth defending

**`Account` is separate from `Student`.** Verifiers and administrators have no
portfolio, and a public profile must never be able to reach a password hash or
a role. Keeping login identity on a different entity from publishable profile
data makes that a structural property rather than a discipline.

**One `Achievement` entity with an `AchievementType`**, instead of four tables
for projects, certifications, internships and competitions. They share the same
review workflow, the same ownership rules and the same shape. The type keeps
each item scored in exactly one category, which is the mechanism that satisfies
*"a single achievement should not be counted multiple times across different
categories."* The interface still presents four separate sections. The cost is
some columns being null for some types, which the forms handle by asking only
for what the chosen type needs.

**`VerificationRequest` uses two nullable foreign keys**, one to `Skill` and one
to `Achievement`, with a `SubjectType` saying which is set, rather than a
generic `subject_id` column. The database keeps referential integrity, and a
reviewer queue is an ordinary join rather than a polymorphic lookup. The
invariant that exactly one is set is enforced by the static factory methods.

**`VerificationDecision` is append-only** and snapshots the reviewer's name and
role at the time. Nothing in the application updates or deletes a row. That is
what makes the history worth reading: a verified claim can always be traced to a
person, even after that account changes.

**`SkillCategory` is an enum, not a table.** A student cannot invent a category
to escape review, every verifier scope is guaranteed to match a real category,
and the domain leaderboards work from a closed set. The cost is that adding a
category needs a deployment — the administration page states this rather than
offering a form that does nothing.

**`Evidence` carries a denormalised `student_id`** as well as its skill. Access
checks are the most frequently executed query in the application and the most
important to get right; not having to walk a lazy association to find the owner
keeps them simple.

**Reputation is never stored.** It is computed from the database on every read.
There is no cached score to drift, invalidate or tamper with.
`ReputationSnapshot` exists only to draw the growth chart, and it is explicitly
a record of history rather than a source of truth.

---

## 5. The verification state machine

```
                  +-------------------+
                  |    UNVERIFIED     |<---------------+
                  |     worth 0       |                |
                  +---------+---------+                |
                            |                          |
          submit (needs evidence, owner only)          |
                            |                          |
                            v                          | MORE_INFO
                  +-------------------+                | (resubmittable)
                  |      PENDING      |                |
                  |     worth 0       |----------------+
                  |  claim locked     |
                  +----+---------+----+
                       |         |
              APPROVED |         | REJECTED (reason required)
    needs >= 1 document|         |
    at a verified tier |         |
                       v         v
          +-----------------+  +-------------------+
          |    VERIFIED     |  |     REJECTED      |
          |   earns points  |  |     worth 0       |
          |  claim frozen   |  +---------+---------+
          +-----------------+            |
                                 adding new evidence
                                         |
                                         +--> back to UNVERIFIED
```

Transitions happen only inside `VerificationService.decide`, which checks four
things before writing anything:

1. the request is still open, so one decision cannot be applied twice;
2. the reviewer holds a scope covering the category;
3. the reviewer is not the owner, checked by portfolio identity and by email;
4. an approval rests on at least one document graded as proof.

**Locking.** A pending claim and its evidence cannot be changed, because
altering what is under review while it is under review would make the decision
meaningless. A verified claim is frozen for a different reason: its level,
category and accepted evidence are what a reviewer approved, so changing them
afterwards would silently alter a signed decision.

---

## 6. The scoring engine

`ScoringService` is a pure function of what is in the database. It holds no
state, is never handed a number by a browser, and every figure it returns
arrives inside a record that also carries the inputs that produced it — which is
what lets the interface show the arithmetic rather than only the answer.

```java
public record Reputation(
        Student student,
        int total,
        int skillPoints,
        int achievementPoints,
        int endorsementPoints,
        List<SkillAward> skillAwards,          // base, strength, bonus, total
        List<AchievementAward> achievementAwards,
        EndorsementAward endorsements,         // counted, ignored, raw, cap, awarded
        List<DomainScore> domains,
        long verifiedSkills,
        long verifiedAchievements,
        long pendingItems,
        String rulesVersion) { }
```

Returning the components rather than a bare integer is the design decision that
makes *"students should be able to see exactly how their reputation score was
calculated"* achievable. The dashboard, the public profile and the per-skill
breakdown all render from these records, so no template recomputes anything and
none of them can disagree with the engine.

Component awards are rounded individually and then summed, so the breakdown on
screen adds up exactly to the headline total. `ScoringServiceTest` asserts this.

Full derivation in [`SCORING.md`](SCORING.md).

---

## 7. The presentation layer

### Template organisation

Thymeleaf with shared fragments, no layout dialect. Each page includes
`fragments/head`, a shell (`fragments/sidebar` plus `fragments/topbar`, or
`fragments/public`), and `fragments/flash`.

`fragments/bits.html` holds the reusable pieces: the status badge, the tier
badge, the confidence indicator, avatars, person cells, the reputation
composition bar, the strength meter, magnitude bars and the empty state. Having
these in one place is what makes a *Verified* badge look and read identically on
a dashboard, a public profile and a reviewer queue — which matters when the
entire product is a claim about trustworthiness.

### The design system

`static/css/app.css`, organised tokens first and components second. No CSS
framework, no web fonts: the content security policy permits styles from this
origin only, and the interface therefore renders identically with no network.

Dark mode is a **selected** second set of token values, declared under both
`prefers-color-scheme` and a `data-theme` scope, not an inverted filter.

### Charts

Server-rendered HTML and CSS. No charting library, which keeps the page free of
JavaScript entirely.

- **Magnitude comparisons** (skills by category, domain reputation, verified
  skills per category) use horizontal bars in a **single hue**, because they
  compare size and a second hue would imply a kind that is not there.
- **Reputation composition** is the one categorical chart: a segmented bar with
  a 2px surface gap between segments and three hues validated for
  colour-vision-deficiency separation in both light and dark mode. Every segment
  is also named and numbered in the legend, so identity never rests on colour.
- **Reputation growth** is a single-series column chart, so it carries no legend
  — the heading names it — and it ships a table view beneath.
- **Status** always uses a reserved palette paired with an icon and a word.
  Nothing in this application communicates state by colour alone.

---

## 8. Error handling

`GlobalErrorAdvice` turns the exceptions the application raises on purpose into
something a person can act on.

| Thrown | Meaning | Response |
|---|---|---|
| `RuleViolationException` | A business rule was broken: duplicate, self-action, invalid file, disallowed transition | Flash message on the page the user came from |
| `AccessDeniedException` | Not permitted | 403 with `error/denied` |
| `NotFoundException` | No such record | 404 with `error/not-found` |
| `MaxUploadSizeExceededException` | File too large | Flash message |
| Anything else | Unexpected | Logged with a stack trace; generic `error/failure` page |

A broken rule is an ordinary outcome of using the site rather than a fault, so
it does not deserve an error screen. Genuinely unexpected failures are logged
server-side and shown as a generic message, because an error page is not the
place to describe the internals of the system to whoever happens to be looking.

The return path for a rule violation uses only the **path** of the referring
URL, and only when it matches a known prefix, so a crafted `Referer` header
cannot turn a flash message into an open redirect.

---

## 9. Trade-offs, stated plainly

| Decision | Gained | Given up |
|---|---|---|
| Server-rendered Thymeleaf | One deployable, no API surface to secure separately, works without JavaScript | No client-side interactivity; a full page load per action |
| H2 by default | Zero-setup demonstration, fast tests | Nothing persists between runs unless the MySQL profile is used |
| Categories as an enum | No invented categories, scopes always valid | Adding one needs a deployment |
| One `Achievement` table | One workflow, one review path, counted once | Some columns null for some types |
| Reputation computed, never stored | Cannot drift or be tampered with | Recomputed per request; would need caching at scale |
| `ddl-auto=update` | No migration setup for a project this size | Wrong once the schema matters; use Flyway |
| Append-only decisions | A defensible audit trail | A reviewed skill can never be deleted |
| No charting library | No JavaScript, no supply chain, renders offline | Simple chart forms only |

---

## 10. Where to start reading the code

| To understand | Read |
|---|---|
| The central security claim | `VerificationService.decide` |
| The reputation model | `ScoringService.reputationOf`, then `strengthOf` |
| Why a status cannot be forged | `Skill.applyStatus` and its comment |
| How authorisation layers combine | `SecurityConfig`, then any service method |
| Upload safety | `StorageService.store` |
| What the demonstration data proves | `DataSeeder.reviewCohort` |
| Whether the claims hold | `SecurityRulesTest` |
