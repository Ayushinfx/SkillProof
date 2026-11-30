# SkillProof

**Evidence-based student skill verification and professional reputation platform.**

> Do not claim your skills. Prove them.

A resume is a list of assertions. SkillProof is a portfolio where every skill
carries evidence, an authorised reviewer checks that evidence, and the reputation
score expands into the exact reviewed work that produced it.

---

## Table of contents

- [Why this exists](#why-this-exists)
- [Running it](#running-it)
- [Demonstration accounts](#demonstration-accounts)
- [A five-minute walkthrough](#a-five-minute-walkthrough)
- [Features](#features)
- [How verification works](#how-verification-works)
- [The reputation model](#the-reputation-model)
- [Security](#security)
- [Architecture](#architecture)
- [Testing](#testing)
- [Configuration](#configuration)
- [Deploying with MySQL](#deploying-with-mysql)
- [Project layout](#project-layout)
- [Limitations and honest gaps](#limitations-and-honest-gaps)
- [Further documentation](#further-documentation)

---

## Why this exists

Students list programming languages, frameworks, leadership, internships and
hackathon wins. There is normally no structured way to tell which of those claims
is backed by work and which was added because it looked good in a list.

The practical result is that everybody is assumed to be exaggerating, which is
unfair to the students who are not. A student who genuinely shipped something
looks identical to one who read about it.

SkillProof separates the two, and makes the separation visible:

| State | What it means | Reputation earned |
|---|---|---|
| **Unverified** | Added by the student, nothing checked | **Zero** |
| **Pending** | Submitted with evidence, in a reviewer queue | **Zero** |
| **Verified** | A named reviewer checked the evidence and signed the decision | Points, per the published model |
| **Rejected** | Reviewed and not accepted, with a written reason | **Zero** |

Unverified claims are still shown on a public profile, clearly labelled. Hiding
them would make the profile a marketing page rather than a record.

---

## Running it

**Requirements:** Java 17 or newer. That is all — no database to install, no
Node, no Maven (the wrapper fetches it).

```bash
git clone https://github.com/Ayushinfx/SkillProof.git
cd SkillProof

./mvnw spring-boot:run        # macOS / Linux
mvnw.cmd spring-boot:run      # Windows
```

Open <http://localhost:8080>.

The default profile runs on an in-memory H2 database and seeds a realistic
cohort of ten students on first start, so the application is fully populated the
moment it comes up. Nothing persists between runs, which is exactly what you
want for a demonstration. For a real deployment see
[Deploying with MySQL](#deploying-with-mysql).

Run the tests with:

```bash
./mvnw test
```

### If something goes wrong

| Symptom | Cause and fix |
|---|---|
| `release version 17 not supported` | Java below 17. Check with `java -version`. |
| Port 8080 already in use | `PORT=8081 ./mvnw spring-boot:run` |
| No demonstration data | The seeder only runs on an empty database, by design. Restart to get a fresh in-memory one. |
| Want an empty platform | Set `skillproof.seed.enabled=false`. |

---

## Demonstration accounts

Seeded automatically on an empty database.

| Role | Email | Password |
|---|---|---|
| Student | `ananya-rao@demo.skillproof.dev` | `skillproof123` |
| Student | `meera-nair@demo.skillproof.dev` | `skillproof123` |
| Verifier (software) | `verifier.software@skillproof.dev` | `verify1234` |
| Verifier (AI, cloud, security) | `verifier.data@skillproof.dev` | `verify1234` |
| Verifier (non-technical) | `verifier.campus@skillproof.dev` | `verify1234` |
| Administrator | `admin@skillproof.dev` | `admin1234` |

Any seeded student works: the email is their name in lowercase, hyphenated, at
`demo.skillproof.dev`.

**The seeded data is not fabricated rows.** `DataSeeder` creates students, their
claims and their evidence, then submits everything through the real
`VerificationService` and has the seeded verifier accounts make genuine
decisions on them. Every verified claim in the demonstration therefore has a
real reviewer name, timestamp, reason and granted tier behind it, and a mix of
approvals, rejections and information requests is produced on purpose. If the
workflow were broken, seeding would fail rather than quietly produce a database
that merely looks right.

---

## A five-minute walkthrough

This is the path to follow during an evaluation. It demonstrates the one thing
that matters: a student cannot verify their own work.

1. **Start signed out.** Open <http://localhost:8080>. The counters in the hero
   and the "top profile" card are live database queries, not fixtures.
2. **Open a public profile** from the Discover page. Note that verified and
   unverified skills are both listed and badged, and that the reputation panel
   expands into a breakdown.
3. **Sign in as a student** (`ananya-rao@demo.skillproof.dev`). Go to **My
   skills** and open **Full breakdown** on any skill. Every number is shown with
   the arithmetic that produced it: tier weight, complexity, recency, and the
   diminishing position factor.
4. **Add a skill.** It appears immediately as *Unverified*, worth zero. Try to
   find a control anywhere that marks it verified. There is not one.
5. **Attach evidence** to it from the Evidence page. It is filed at the
   *Self-reported* tier, whose weight is 0.05. Note that the reputation does not
   move.
6. **Send it for verification.** The skill becomes *Pending* and is now locked:
   you cannot edit it or its evidence while a reviewer holds it.
7. **Sign out, and sign in as a verifier** (`verifier.software@skillproof.dev`).
   The submission is in the queue. Open it, grade each piece of evidence, and
   approve or reject it. Try approving while grading everything as merely
   *Endorsed* — it is refused, because an approval must rest on evidence somebody
   accepted as proof.
8. **Sign back in as the student.** The skill is verified, the reputation has
   moved, and **Verification** shows who decided, when and why.
9. **Sign in as the administrator** (`admin@skillproof.dev`). Look at
   **Verifiers** to see that review authority is granted per category, and
   **Audit log** to see the append-only trail.

**To see the self-verification guard directly:** as the administrator, promote
the student Ananya to *Verifier* on the Accounts page and grant her the
*Programming Languages* scope. Sign in as her and open the review queue: her own
submissions are absent from it, and the review page refuses to open them.

---

## Features

### For students

- Full professional profile: photograph, college, department, year, biography,
  interests, and GitHub, LinkedIn and website links.
- A permanent public profile address, `/p/your-name`, which survives a name
  change so a link already on a resume keeps working.
- Skills across 17 categories in two groups, each with an independent
  verification status and its own evidence strength.
- Evidence as links, uploaded documents (PDF or image), or both, with a
  complexity rating and a completion date.
- A portfolio of projects, certifications, internships and competition results,
  each reviewed on its own.
- A transparent score breakdown on every skill, down to individual evidence.
- Endorsements received and given.
- A dashboard with reputation growth, category distribution, verification
  state, profile completeness and recent activity.

### For verifiers

- A queue scoped to the categories an administrator granted them.
- Per-document tier grading rather than a single approve button.
- Approve, reject, or request more information, with a written reason required
  for the latter two.
- Access to private evidence documents, which no other student can see.
- A permanent, attributed decision history.

### For administrators

- Platform statistics, all counted live.
- Account management: role changes and suspensions, with self-lockout refused.
- Verifier scope management per category.
- Reported profile handling.
- The skill catalogue, presented read-only because it is compiled in.
- An append-only audit log.

### Public

- Landing page, a how-it-works explainer, and the complete scoring model.
- Student discovery with search and filters by college, department, category and
  verification.
- Domain leaderboards, plus per-skill boards and an overall table.

---

## How verification works

```
Student adds a skill                      status: UNVERIFIED   worth: 0
        |
        v
Student attaches evidence                 tier: SELF (0.05)
        |                                 (a link or an upload; never auto-verified)
        v
Student submits for review                status: PENDING      worth: 0
        |                                 claim and evidence now locked
        v
Routed by category to reviewers
holding that scope
        |
        v
Reviewer grades each document
and decides
        |
        +---> APPROVED    status: VERIFIED     earns points
        |                 requires at least one document at
        |                 Issuer verified or Independently verified
        |
        +---> REJECTED    status: REJECTED     worth: 0, reason required
        |
        +---> MORE_INFO   status: UNVERIFIED   worth: 0, resubmittable
        |
        v
Immutable VerificationDecision written:
who, when, what, why, tier granted
        |
        v
Reputation recomputed from the database
```

### The four evidence tiers

Only a reviewer can move evidence up this table.

| Tier | Meaning | Weight | Counts as proof |
|---|---|---|---|
| Self-reported | The student says so, nobody has checked | 0.05 | No |
| Endorsed | A credible person vouched for it | 0.40 | No |
| Issuer verified | Confirmed against the issuing organisation | 0.80 | **Yes** |
| Independently verified | Confirmed from a primary source such as a repository | 1.00 | **Yes** |

The 0.05 on the first row is the whole product in one number. Uploading a
certificate and calling it proof moves a score by almost nothing.

---

## The reputation model

Published in full in the application at `/scoring`, which reads the same
configuration object the engine uses — so the explanation cannot drift from the
behaviour. Full derivation in [`docs/SCORING.md`](docs/SCORING.md).

```
reputation = skill points + portfolio points + endorsement points
```

### Four rules that hold without exception

Each has a test in `ScoringServiceTest`.

1. **An unverified claim earns nothing.** Not a reduced amount. Zero.
2. **Nothing is counted twice.** Each portfolio item is awarded once under its
   own type; the same link cannot be filed twice against one skill; the same
   person cannot endorse one skill twice.
3. **Rejected work earns nothing.**
4. **No request can change a score.** Scores are computed from the database on
   every read. There is no stored score to tamper with.

### Evidence strength, 0 to 100, per skill

```
contribution = tier weight x complexity x recency x position factor
strength     = 100 x (1 - e^(-raw / 15))
```

- **Complexity** is 1 to 5, claimed by the student and confirmed or revised by
  the reviewer.
- **Recency** decays exponentially over a 36-month constant but never below
  0.5, because a verified internship from three years ago is still a real
  internship.
- **Position factor** multiplies each successive piece of evidence on one skill
  by 0.7 again, so the tenth weak link adds almost nothing. Padding a profile is
  not a strategy here.
- The **saturating curve** gives the scale a real ceiling, and makes the gap
  between no evidence and some evidence far larger than between good and
  excellent. That is the right shape: the first verified piece of proof is what
  changes what a claim means.

### Points

| Item | Points |
|---|---|
| Verified basic skill | 10 |
| Verified intermediate skill | 20 |
| Verified advanced skill | 30 |
| Verified project | 20 |
| Verified internship | 30 |
| Verified certification | 10 |
| Verified competition result | 15 |
| Credible endorsement | 5 (weighted and capped) |

A verified skill earns its base plus a quality bonus:

```
points = base + round(base x 0.5 x strength / 100)
```

Additive rather than a penalty, so verification is always worth having. At
perfect evidence strength a claim earns 1.5x its base; with thin evidence it
earns close to the base and never less.

### Endorsements are deliberately weak

Four constraints apply at once, because an endorsement is the easiest thing here
to arrange between friends:

- **Nothing on an unverified skill.** They can never substitute for review.
- **At most 3 per skill count.** A crowd cannot lift one claim indefinitely.
- **Capped at 20% of points from verified work.** A student with no verified
  work has nothing for endorsements to multiply.
- **Never your own, never twice.** Enforced by a check *and* a unique database
  constraint.

A fellow student is weighted 0.6 and a reviewer 1.0, and an endorser at the same
college counts for half, because mutual endorsement inside one cohort is the
easiest kind to arrange.

### What the number is not

A SkillProof reputation measures evidence that has been reviewed. It is not a
measure of intelligence, potential or professional competence, and it is not
comparable across people who have had different amounts of opportunity to
collect reviewable work. The application says so on the scoring page, on every
public profile, and in the footer.

---

## Security

Full detail in [`docs/SECURITY.md`](docs/SECURITY.md). Every item below is
covered by a test in `SecurityRulesTest`.

### A student cannot verify their own work

Four independent mechanisms, because this is the claim everything else rests on:

1. **There is no setter to bind to.** `Skill` and `Achievement` expose
   `applyStatus(...)`, not `setStatus(...)`. Spring's request data binder matches
   on JavaBean property name, so no HTTP parameter can reach a verification
   status however the request is crafted.
2. **One code path writes a status.** Every transition goes through
   `VerificationService`. Nothing else holds a reference that could write one.
3. **Nobody reviews their own submission.** Checked by portfolio identity *and*
   by email address, so a verifier who also has a student profile is blocked
   from their own work. The check runs on the review page as well as on the
   decision, because the page shows private evidence.
4. **An approval must rest on accepted proof.** Approving a skill is refused
   unless at least one document was graded *Issuer verified* or *Independently
   verified*.

### A student cannot grant themselves privileges

- Registration has no role parameter and the service hard-codes `STUDENT`.
  Sending `role=ADMIN` to `/register` changes nothing — there is a test for
  exactly that.
- `/admin/**` requires the administrator role at the URL layer *and* through
  `@PreAuthorize` at the method layer.
- An administrator cannot remove their own administrator rights or suspend
  themselves, so the platform cannot be locked out of itself by one click.
- Review authority is granted per category and never comes with the role. A
  verifier with no scope sees an empty queue, which is the safe default.
- Demoting a verifier deletes their scopes, so stale authority cannot survive.

### Private material stays private

- Uploaded documents are written outside the classpath and outside the static
  resource roots, so no URL reaches one directly. The only route is
  `/evidence/{id}/file`, which checks the requester is the owner or a reviewer.
- A public profile states that a supporting document exists without exposing it.
- Rejection reasons and reviewer notes are never in a public profile model.
- Password hashes and roles live on `Account`, which is not what a public
  profile renders.

### Uploads are validated, not trusted

- Declared content type must be in an allowlist (PDF, PNG, JPEG, WebP).
- Extension must match the allowlist independently.
- Size is capped at 5 MB, by the servlet container *and* by `StorageService`.
- **The leading bytes are inspected**, so renaming a script to `.pdf` does not
  get it through.
- The stored filename is a generated UUID; the browser-supplied name is only
  ever displayed, never used as a path, so `../../application.properties` cannot
  escape the upload directory.

### The rest

- BCrypt password hashing, minimum 8 characters.
- CSRF protection on, with tests proving a POST without a token is refused.
- A content security policy that permits scripts and styles from this origin
  only, with `frame-ancestors 'none'`.
- A suspended account is marked *disabled* at the authentication layer, not
  merely hidden.
- The H2 console is deliberately **not** enabled: it would be a route to edit a
  verification status without passing through the application.
- Links are accepted only with an `http` or `https` scheme, so `javascript:` and
  `data:` URLs cannot reach a public profile. Thymeleaf escapes all output by
  default.
- Verification decisions, role changes, suspensions, scope changes and report
  outcomes are written to an append-only audit log.
- Error pages show a status and nothing else; stack traces go to the server log.

---

## Architecture

A single Spring Boot application, server-rendered with Thymeleaf. One process,
one deployable JAR, no separate frontend build.

```
Browser
   |
   |  HTTPS, session cookie, CSRF token
   v
+---------------------------------------------------------------+
|  Web layer  (com.skillproof.web)                              |
|  Thin controllers. Read the principal, call a service,         |
|  put results in the model. No business rules, no entity        |
|  binding straight from a form.                                 |
+---------------------------------------------------------------+
   |                                      ^
   v                                      |
+---------------------------------------------------------------+
|  Service layer  (com.skillproof.service)                      |
|  Every rule lives here: ownership, state transitions,          |
|  scoring, scope, duplicate and self-action guards.             |
|  VerificationService is the ONLY writer of a status.           |
+---------------------------------------------------------------+
   |                                      ^
   v                                      |
+---------------------------------------------------------------+
|  Repositories  (com.skillproof.repo)   Spring Data JPA        |
+---------------------------------------------------------------+
   |
   v
+---------------------------------------------------------------+
|  H2 in memory (default)  /  MySQL (mysql profile)             |
|  Uploads on the filesystem, outside the servable roots.        |
+---------------------------------------------------------------+
```

Cross-cutting: `SecurityConfig` for authentication and URL rules,
`GlobalModelAdvice` for per-page context, `GlobalErrorAdvice` for error
handling, `ScoringProperties` and `StorageProperties` for typed configuration.

### Why Spring Boot and Thymeleaf

The project specification proposes React with Firebase. This implementation uses
the existing Spring Boot codebase instead, which the specification explicitly
permits ("if an existing project repository already uses another suitable stack,
inspect it before making technology changes"). The reasons:

- The real requirement behind that section is **server-side authority** over
  verification and scoring. Spring Boot provides it natively; the engine simply
  cannot be reached by a client.
- Firebase Cloud Functions require the paid Blaze plan, which collides with the
  specification's own instruction not to introduce paid APIs.
- Firestore rules and Functions cannot be provisioned or tested without a live
  Firebase project, so a Firebase implementation could not be demonstrated as
  *working* — which the specification insists on.
- One deployable JAR with an embedded database runs anywhere Java 17 does, with
  no credentials to configure before an evaluation.

Full reasoning, the data model and the entity-relationship diagram are in
[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) and
[`docs/DATABASE.md`](docs/DATABASE.md).

---

## Testing

```bash
./mvnw test
```

**111 tests, all passing.**

| Suite | Tests | What it proves |
|---|---|---|
| `ScoringServiceTest` | 27 | The four scoring rules, evidence strength curve behaviour, endorsement caps, domain attribution, and that the breakdown sums exactly to the headline total. Pure unit tests, no Spring context. |
| `SecurityRulesTest` | 30 | Self-verification, privilege escalation, ownership, private evidence visibility, endorsement loops, CSRF and anonymous access. One test per security claim in this README. |
| `VerificationWorkflowTest` | 21 | The workflow end to end against a real database: all three outcomes, locking, duplicate prevention, audit entries and notifications. |
| `PageRenderingTest` | 29 | Every page rendered against data in every verification state, asserting the body is complete rather than merely a 200. |
| `ApplicationSmokeTest` | 4 | The context loads and the scoring configuration is genuinely bound rather than silently defaulted. |

The most valuable tests are the negative ones. `SecurityRulesTest` asserts that
posting `role=ADMIN` to the registration form still produces a student, that a
verifier who is also a student cannot approve their own submission, and that a
student cannot download another student's evidence document.

`PageRenderingTest` exists because of a lesson worth passing on. Thymeleaf
streams its output, so a template that fails halfway through has **already
committed a 200 response** and simply stops writing. A sweep that checks status
codes reports such a page as healthy while it is in fact truncated. Two real
template bugs hid behind exactly that, so these tests assert the response
contains its closing tag and a known marker, and they render against a fixture
holding skills in all four verification states, because several templates only
touch their broken branch when the data reaches it.

See [`docs/TESTING.md`](docs/TESTING.md) for the full list and for manual test
cases covering the browser paths that automated tests do not reach.

---

## Configuration

Everything is in `src/main/resources/application.properties`. The scoring
section is the interesting part: the engine reads these values and so does the
public `/scoring` page, so changing one changes both at once and the published
explanation stays true.

| Property | Default | Effect |
|---|---|---|
| `skillproof.seed.enabled` | `true` | Seed demonstration data on an empty database |
| `skillproof.storage.directory` | `data/uploads` | Where evidence documents are written |
| `skillproof.storage.max-file-size` | `5242880` | Per-file ceiling in bytes |
| `skillproof.scoring.rules-version` | `2.0` | Shown beside every score |
| `skillproof.scoring.verified-skill-basic` | `10` | Base points |
| `skillproof.scoring.verified-skill-intermediate` | `20` | Base points |
| `skillproof.scoring.verified-skill-advanced` | `30` | Base points |
| `skillproof.scoring.verified-project` | `20` | Base points |
| `skillproof.scoring.verified-internship` | `30` | Base points |
| `skillproof.scoring.verified-certification` | `10` | Base points |
| `skillproof.scoring.verified-competition` | `15` | Base points |
| `skillproof.scoring.credible-endorsement` | `5` | Before weighting and the cap |
| `skillproof.scoring.evidence-quality-weight` | `0.5` | Size of the quality bonus |
| `skillproof.scoring.endorsements-counted-per-skill` | `3` | Per-skill endorsement limit |
| `skillproof.scoring.endorsement-share-cap` | `0.20` | Endorsement share of verified-work points |
| `skillproof.scoring.same-college-endorsement-factor` | `0.5` | Discount inside one cohort |
| `skillproof.scoring.recency-decay-months` | `36` | Decay constant |
| `skillproof.scoring.recency-floor` | `0.5` | Evidence never decays below this |
| `skillproof.scoring.diminishing-factor` | `0.7` | Per-position multiplier |
| `skillproof.scoring.strength-scale` | `15` | Saturating curve scale |

`ApplicationSmokeTest` asserts these are actually bound, because a wrong prefix
would leave the engine running on compiled defaults while the scoring page
displayed the same defaults — the two agreeing with each other while ignoring
the configuration entirely.

---

## Deploying with MySQL

```bash
DB_USER=skillproof DB_PASSWORD=yourpassword \
  ./mvnw spring-boot:run -Dspring-boot.run.profiles=mysql
```

Or as a JAR:

```bash
./mvnw clean package
DB_USER=skillproof DB_PASSWORD=yourpassword \
  java -jar -Dspring.profiles.active=mysql target/skillproof-1.0.0.jar
```

Credentials come from the environment and are never committed. See
`.env.example` for the full list and `application-mysql.properties` for the
profile.

For a real deployment:

- Set `skillproof.seed.enabled=false`.
- Point `UPLOAD_DIR` at storage outside the application directory, so a
  redeploy cannot remove evidence documents.
- Terminate TLS in front of the application.
- Replace `spring.jpa.hibernate.ddl-auto=update` with a migration tool such as
  Flyway before the schema matters.
- Change the seeded administrator password, or do not seed at all.

For Vercel, see [`docs/VERCEL.md`](docs/VERCEL.md). The repository includes a
`Dockerfile.vercel` for deploying the Spring Boot server as a Vercel HTTP
container; it requires an external MySQL database, and file uploads currently
use temporary container storage.

---

## Project layout

```
src/main/java/com/skillproof/
  SkillProofApplication.java
  config/     SecurityConfig, ScoringProperties, StorageProperties, exceptions
  domain/     13 entities, 11 enums
  repo/       13 Spring Data repositories
  service/    12 services; every business rule lives here
  web/        10 controllers plus model and error advice
  seed/       DataSeeder, which drives the real workflow

src/main/resources/
  application.properties            default profile, H2, scoring model
  application-mysql.properties      production profile
  static/css/app.css                the design system, tokens first
  static/img/favicon.svg
  templates/
    fragments/   head, icons, sidebar, topbar, flash, public, bits
    auth/        login, register
    student/     dashboard, skills, skill-breakdown, evidence,
                 achievements, profile-edit, verification
    profile/     public
    verify/      queue, review
    admin/       overview, accounts, verifiers, reports, categories, audit
    error/       denied, not-found, failure
    landing, how-it-works, scoring, discover, leaderboard,
    endorsements, notifications, settings

src/test/java/com/skillproof/
  ScoringServiceTest, SecurityRulesTest,
  VerificationWorkflowTest, ApplicationSmokeTest

docs/
  ARCHITECTURE.md  DATABASE.md  SCORING.md  SECURITY.md  TESTING.md
```

### Notes on the design

- **The interface is built from a token-first CSS design system**, no framework
  and no web fonts, so it renders identically with no network. Dark mode is a
  selected second set of token values rather than an inverted filter.
- **Charts are server-rendered HTML and CSS.** No charting library. Magnitude
  comparisons use a single hue; the one categorical chart (reputation
  composition) uses a three-colour palette validated for colour-vision
  deficiency separation in both light and dark mode. Every chart has a table
  view, and every status badge carries an icon and a word so colour is never the
  only channel.
- **No entity is bound directly from a form.** Controllers accept parameters or
  a dedicated form record, which is what makes "there is no setter to bind to"
  a real defence rather than a coincidence.

---

## Limitations and honest gaps

Stated plainly, because a project that claims to be about verifiable honesty
should not oversell itself.

- **Verification is human, not automated.** "Independently verified" means a
  reviewer looked at a repository and judged it. There is no GitHub API
  integration confirming commit authorship, and no issuer API confirming a
  certificate. The tier names describe what a reviewer asserted.
- **The skill catalogue is a compiled enumeration.** Adding a category needs a
  code change and a deployment. The administration page says so rather than
  offering a form that does nothing. The upside is that a student cannot invent
  a category to dodge review.
- **Reputation growth history is partly interpolated in the demonstration
  data.** Real snapshots are taken whenever a review closes, but the seeder
  backdates a series towards each current total because the underlying evidence
  dates cannot be rewound. The most recent point is always the real figure, and
  `DataSeeder` says so in a comment.
- **No email.** Notifications are in-app only.
- **No profile photograph upload.** A photograph is a URL to an external image.
  Evidence documents are uploaded; avatars are not.
- **`ddl-auto=update`** is convenient for a project of this size and wrong for
  one where the schema matters. Use Flyway before that point.
- **No rate limiting.** A determined script could flood registrations or
  endorsement attempts. The unique constraints keep the data correct, but the
  volume is not bounded.
- **Domain reputation covers skills only.** Portfolio items count towards the
  total but are not attributed to a single domain, because a project can serve
  several and inventing an attribution would be a guess presented as a fact.
- **Not penetration tested.** The security properties listed above are the ones
  that are designed in and covered by tests. That is not the same as an audit.

---

## Further documentation

| Document | Contents |
|---|---|
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | Layered design, request flow, why this stack, key decisions and trade-offs |
| [`docs/DATABASE.md`](docs/DATABASE.md) | Entity-relationship diagram, every table and column, constraints and indexes |
| [`docs/SCORING.md`](docs/SCORING.md) | Full derivation of the model with worked examples |
| [`docs/SECURITY.md`](docs/SECURITY.md) | Threat model, each defence and where it lives in the code |
| [`docs/TESTING.md`](docs/TESTING.md) | Automated test inventory and manual test cases |

---

## Licence

Released for educational use. See [LICENSE](LICENSE).

---

**SkillProof** — Your skills. Your work. Your proof.
