# Testing

```bash
./mvnw test
```

**111 automated tests across 5 suites. All passing.**

```
Tests run: 111, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

---

## 1. Philosophy

The valuable tests in this project are the **negative** ones.

A test asserting that an approved skill earns points is worth having, but it
confirms the happy path everybody already assumed. The tests that earn their
place assert that a student posting `role=ADMIN` to the registration form still
becomes a student, that a verifier who is also a student cannot approve their own
submission, and that thirty endorsements on unverified skills produce zero
points.

Those are the claims the README makes. If one of them were untested it would be
an assertion of good intentions.

Three principles:

1. **Every security claim in the README has a test.** `SECURITY.md` names the
   test method beside each defence, so a claim can be checked rather than
   trusted.
2. **The scoring engine is tested as a pure function**, with no Spring context
   and no database, because it is one. That makes those 27 tests run in under a
   second and makes a failure unambiguous.
3. **The workflow is tested against a real database**, because the properties
   worth proving there are about state transitions and persistence.
4. **A 200 is not evidence that a page works.** Thymeleaf streams output, so a
   failing template has already committed a 200 before it stops writing. Every
   rendering assertion checks the body is complete, not just the status.

---

## 2. Suites

| Suite | Tests | Kind | Runtime |
|---|---|---|---|
| `service/ScoringServiceTest` | 27 | Unit, no Spring | ~0.9 s |
| `SecurityRulesTest` | 30 | Integration, MockMvc plus services | ~17 s |
| `VerificationWorkflowTest` | 21 | Integration, services plus database | ~8 s |
| `PageRenderingTest` | 29 | Integration, renders every page | ~34 s |
| `ApplicationSmokeTest` | 4 | Context and configuration binding | ~13 s |

Integration tests run on the `test` profile: H2 with `create-drop`, seeding
disabled so each test builds the exact fixture it needs, and uploads directed to
`target/test-uploads`.

Every test method lives inside a `@Nested` class. Surefire attributes a
top-level method to the first nested class it reports, which makes per-class
counts misleading in a mixed class; keeping everything nested means the report
can be read at face value.

---

## 3. `ScoringServiceTest` — 27 tests

Organised by the four rules the README states.

### Rule: an unverified claim earns nothing — 4

| Test | Asserts |
|---|---|
| `unverifiedSkillWithStrongEvidenceEarnsZero` | Advanced skill, tier AUTO, complexity 5, brand new: **zero** |
| `pendingSkillEarnsZero` | Pending is zero, not partial credit |
| `unverifiedAchievementEarnsZero` | Same for portfolio items |
| `verifyingTheSameSkillThenMakesItEarn` | Flipping only the status turns zero into points, so nothing else was the cause |

The last one is the control: it changes one variable and nothing else.

### Rule: rejected work earns nothing — 2

`rejectedSkillEarnsZero`, `rejectedAchievementEarnsZero`.

### Rule: nothing is counted twice — 3

| Test | Asserts |
|---|---|
| `eachAchievementIsAwardedExactlyOnceUnderItsOwnType` | A project and an internship produce exactly two awards |
| `theBreakdownAddsUpExactlyToTheHeadlineTotal` | Summing the component awards equals the headline total |
| `aSkillAwardIsItsBasePlusItsOwnQualityBonus` | No hidden term in a skill award |

The middle test is what makes the on-screen breakdown defensible. Rounding each
component separately and then summing could easily drift from a total rounded at
the end; this asserts it does not.

### Rule: endorsements cannot substitute for verification — 6

| Test | Asserts |
|---|---|
| `endorsementsOnAnUnverifiedSkillEarnNothing` | 20 verifier endorsements on an unverified skill: **zero** |
| `onlyTheConfiguredNumberPerSkillIsCounted` | 10 endorsements, 3 counted, 7 reported as ignored |
| `theEndorsementComponentIsCappedAsAShareOfVerifiedWork` | The cap binds and equals 20% of verified-work points |
| `aStudentWithNoVerifiedWorkGetsNothingFromEndorsements` | 50 administrator endorsements, no verified work: **zero** |
| `selfEndorsementIsIgnoredEvenIfItReachesTheEngine` | The engine refuses it a second time |
| `anEndorsementFromTheSameCollegeIsWorthLessThanOneFromOutside` | Same-college discount applies |

### Evidence strength — 7

| Test | Asserts |
|---|---|
| `noEvidenceMeansNoStrength` | Zero, Low confidence, no crash |
| `selfReportedEvidenceIsWorthAlmostNothing` | Complexity 5 at tier SELF scores **under 5 out of 100** |
| `aVerifiedTierIsWorthFarMoreThanSelfReported` | More than five times, at equal complexity |
| `tenWeakPiecesDoNotBeatOneStrongPiece` | Diminishing returns actually bite |
| `olderEvidenceCountsLessButNeverNothing` | 120-month-old evidence is lower but still above zero |
| `strengthNeverExceedsOneHundred` | 40 maximal pieces stay within 0 to 100 |
| `confidenceNeedsTwoVerifiedPiecesAndRealComplexity` | Medium with one, High with two plus complexity |

`selfReportedEvidenceIsWorthAlmostNothing` is the single most important test in
the project. It is the arithmetic behind the sentence "uploading a certificate
does not verify anything".

### Domain attribution — 2

`domainPointsSumToTheSkillComponent`, `domainsAreOrderedStrongestFirst`.

### Configuration and edge cases — 3

| Test | Asserts |
|---|---|
| `theModelFollowsConfiguration` | Doubling a configured value changes the output, so nothing is hard-coded |
| `emptyProfileScoresZero` | An empty profile returns zero rather than failing |
| `fixtureHelperActuallySetsIdentifiers` | Guards the test fixture itself |

The last one matters more than it looks. The engine compares identities to spot
self-endorsement, and these objects never reach a database, so the fixture sets
ids by reflection. If that silently stopped working, several
self-endorsement tests would pass for the wrong reason.

---

## 4. `SecurityRulesTest` — 30 tests

One nested class per threat. Each corresponds to a claim in
[`SECURITY.md`](SECURITY.md).

### `NoSelfVerification` — 5

| Test | Asserts |
|---|---|
| `aStudentCannotReachTheReviewerArea` | `GET /verify` as a student: **403** |
| `aStudentCannotPostADecision` | Posting a decision: 403, and the skill stays pending and worth zero |
| `aVerifierWhoIsAlsoAStudentCannotReviewTheirOwnSubmission` | Promotes a student to verifier, grants the matching scope, and still refuses their own work |
| `ownSubmissionsAreAbsentFromTheOwnQueue` | Filtered out of the queue entirely, not merely refused on click |
| `aVerifierCannotEvenOpenTheirOwnSubmissionForReview` | The page is guarded as tightly as the action |

The middle three set up the genuinely dangerous configuration — a reviewer who
is also a student, holding the right scope — and prove the identity check holds.

### `ScopeIsEnforced` — 4

`aVerifierCannotDecideOutsideTheirScope`,
`aVerifierWithNoScopeSeesAnEmptyQueue`,
`demotingAVerifierRemovesTheirScopes`,
`anAdministratorMayReviewEveryCategory`.

### `NoSelfElevation` — 6

| Test | Asserts |
|---|---|
| `addingARoleParameterToRegistrationIsIgnored` | Posts `role=ADMIN` and `status=ACTIVE` to `/register`; the account is a `STUDENT` |
| `aStudentCannotReachAdministration` | Three admin URLs, all 403 |
| `aStudentCannotPostARoleChange` | 403, and the role is unchanged |
| `aVerifierCannotReachAdministration` | 403 |
| `anAdministratorCannotRemoveTheirOwnAdministratorRights` | Refused |
| `anAdministratorCannotSuspendThemselves` | Refused |

### `OwnershipIsEnforced` — 4

Adding evidence to, submitting, deleting and editing another student's skill —
all `AccessDeniedException`.

### `EvidenceVisibility` — 3

`onlyTheOwnerAndReviewersMayDownloadADocument` checks all five cases: owner yes,
verifier yes, administrator yes, another student **no**, anonymous **no**. Plus
an anonymous download redirecting to login, and a public profile being readable
without signing in.

### `EndorsementIntegrity` — 4

Self-endorsement refused, duplicate refused, suspended account refused, and an
endorsement leaving the verification status untouched.

### `CsrfRequired` — 2

The same POST without a token (403) and with one (redirect).

### `SuspensionAndAccess` — 2

Suspension disables the account; eight protected paths redirect anonymous
visitors to login.

---

## 5. `VerificationWorkflowTest` — 21 tests

End to end against a real database.

### The happy path and the approval bar — 3

| Test | Asserts |
|---|---|
| `approvalVerifiesAndAwards` | Zero before, zero while pending, points after; the evidence tier is actually applied |
| `approvalNeedsRealProof` | Grading everything merely `ENDORSED` refuses the approval |
| `approvalWithNoGradingIsRefused` | An approval with no tiers chosen is refused |

### Rejection — 3

`rejectionRecordsAReason` (status, zero points, and a decision row with the
reviewer, reason and timestamp), `rejectionNeedsAReason` (blank refused),
`rejectedWorkCanBeStrengthenedAndResubmitted`.

### Information requests — 1

`moreInfoReturnsTheClaim` — back to `UNVERIFIED`, resubmittable, still zero, and
the history still records `MORE_INFO` rather than pretending it was a rejection.

### Duplicates and replay — 4

`aClosedReviewCannotBeDecidedAgain`, `aSecondSubmissionWhilePendingIsRefused`,
`averifiedSkillCannotBeResubmitted`, `duplicateEvidenceIsRefused`,
`duplicateSkillIsRefused`.

### The submission bar — 2

`evidenceIsRequiredBeforeReview`, `newEvidenceIsNeverBornVerified` — the latter
asserting that evidence always enters at tier `SELF`.

### Locking — 2

`pendingWorkCannotBeChanged` (cannot add evidence, remove evidence or re-level),
`verifiedWorkIsFrozen` (cannot re-level, cannot remove verified evidence, cannot
delete the skill).

### Portfolio items — 2

`achievementsGoThroughReviewToo` (same workflow, awarded once, matching the
configured points), `anAchievementNeedsSomethingCheckable`.

### Trail and messages — 3

`decisionsAreAuditedAndNotified`, `historyIsAttributed`,
`forgedEvidenceIdsAreIgnored`.

---

## 6. `PageRenderingTest` — 29 tests

Renders every page against a fixture that holds skills in **all four**
verification states, plus evidence, portfolio items, an endorsement, an open
review and an open report. The state coverage is the point: several templates
only touch their broken branch once the data reaches it.

Each assertion checks three things, not one:

1. the status is 200;
2. the body is not blank;
3. the body contains both a known marker and its closing `</html>` tag, so a
   truncated page fails.

| Group | Pages |
|---|---|
| `PublicPages` | landing, how-it-works, scoring, discover, leaderboard, login, register, public profile |
| `StudentPages` | dashboard, profile, skills, evidence, achievements, verification, endorsements, notifications, settings, skill breakdown |
| `ReviewerPages` | queue, review detail |
| `AdminPages` | overview, accounts, verifiers, reports, categories, audit |
| `ErrorPages` | denied on GET, denied on POST, not-found |

`ErrorPages.deniedPageRendersOnPost` covers a second real bug: Spring Security
forwards to the access-denied page preserving the original HTTP method, so a
refused POST arrives as a POST. The handler was mapped to GET only, which turned
every refused POST into a 405 and then a 500 error page instead of the denied
page.

---

## 7. `ApplicationSmokeTest` — 4 tests

`contextLoads`, `scoringConfigurationIsBound`,
`theEngineExposesTheSameConfiguration`, `storageConfigurationIsBound`.

The second and third matter more than they look. A wrong property prefix would
leave the engine running on its compiled defaults **while the public `/scoring`
page displayed the same defaults** — the two agreeing with each other while
ignoring the configuration file entirely. These tests assert the values are
genuinely bound, and that the engine and the published page read the same object.

---

## 8. Manual test cases

Automated tests do not cover rendering, layout or the browser paths. These were
verified by hand against a running instance.

### Page rendering

All 29 distinct routes were requested signed out and as each of the three roles
(37 requests in total, since the shared pages were checked once per role).

**A status code alone was not enough, and this is worth recording.** Thymeleaf
streams its output: by the time a template expression fails, the response has
already been committed with a 200 and the server simply stops writing. Two
genuinely broken templates therefore reported as healthy in the status sweep
while serving truncated HTML:

| Template | Bug | Why the sweep missed it |
|---|---|---|
| `student/evidence.html` | `s.isPending()` written outside a `${...}` block, so the expression could not be parsed | Only evaluated when the skill `<select>` iterated, and the page still returned 200 with a half-written body |
| `student/achievements.html` | `grouped[t]` indexed a map with an enum key and resolved to null | Same: 200, truncated body |

Both were found by `PageRenderingTest`, which now asserts the response contains
its closing `</html>` tag and a known marker. The manual sweep below is still
run, but it is no longer the primary check.

| Area | Routes | Result |
|---|---|---|
| Public | `/`, `/how-it-works`, `/scoring`, `/discover`, `/leaderboard`, `/login`, `/register`, `/denied`, `/p/{slug}`, `/css/app.css`, `/img/favicon.svg` | 200 |
| Student | `/dashboard`, `/profile`, `/skills`, `/evidence`, `/achievements`, `/verification`, `/endorsements`, `/notifications`, `/settings`, `/skills/{id}/breakdown` | 200 |
| Verifier | `/verify`, `/verify/{id}` | 200 |
| Administrator | `/admin`, `/admin/accounts`, `/admin/verifiers`, `/admin/reports`, `/admin/categories`, `/admin/audit` | 200 |

The landing page was additionally checked to contain live database figures
rather than literals.

### Manual cases

| # | Case | Steps | Expected |
|---|---|---|---|
| M1 | Register and sign in | Register, sign in | Dashboard, reputation 0, completeness hint shown |
| M2 | Add a skill | Add "Java", Advanced | Appears as *Unverified*; no control anywhere marks it verified |
| M3 | Duplicate skill | Add "java" again | Refused with a message, not a stack trace |
| M4 | Submit with no evidence | Try to submit | No submit control; service refuses if forced |
| M5 | File a link | Add a GitHub URL | Filed at *Self-reported*; reputation does not move |
| M6 | Upload a PDF | Attach a real PDF | Accepted; download works for the owner |
| M7 | Rename a file | Rename `.txt` to `.pdf`, upload | Refused: contents do not match the type |
| M8 | Oversize file | Upload over 5 MB | Refused with a readable message |
| M9 | Bad link scheme | Enter `javascript:alert(1)` | Refused |
| M10 | Submit for review | Submit the skill | *Pending*; editing and evidence changes now blocked |
| M11 | Reviewer queue | Sign in as the scoped verifier | The submission is listed |
| M12 | Weak approval | Approve with everything *Endorsed* | Refused |
| M13 | Proper approval | Grade one piece *Independently verified*, approve | *Verified*; reputation moves; breakdown shows the arithmetic |
| M14 | Out of scope | Sign in as the campus verifier | The programming submission is absent from their queue |
| M15 | Rejection | Reject with a reason | Student sees the reason on `/verification`; score stays 0 |
| M16 | Resubmission | Add stronger evidence | Returns to *Unverified* and becomes submittable |
| M17 | Self-endorsement | Try to endorse your own skill | No control offered; service refuses |
| M18 | Duplicate endorsement | Endorse the same skill twice | Refused |
| M19 | Private evidence | Open another student's `/evidence/{id}/file` | 403 |
| M20 | Public profile | Open `/p/{slug}` signed out | Verified and unverified both shown and labelled; no documents linked |
| M21 | Promote and self-verify | As admin, promote a student to verifier with the matching scope; sign in as them | Their own submissions absent from the queue; review page refuses |
| M22 | Admin self-lockout | As admin, try to demote or suspend yourself | Refused |
| M23 | Audit log | Make a decision, then open `/admin/audit` | The decision is recorded with actor and timestamp |
| M24 | Responsive layout | Resize to phone width | Sidebar becomes a scrolling row; no horizontal page scroll |
| M25 | Dark mode | Switch the OS to dark | Tokens swap; contrast holds; status badges remain legible |
| M26 | No JavaScript | Disable JavaScript | Everything still works; the application ships none |
| M27 | Empty states | Sign in as a fresh account | Every list explains what is missing and what to do |

### Accessibility checks

| Check | Result |
|---|---|
| Status communicated by more than colour | Every badge carries an icon and a word |
| Charts have a non-visual equivalent | Growth and composition charts have table views; bars carry numeric labels |
| Categorical chart colours | Validated for colour-vision-deficiency separation in both modes: worst all-pairs ΔE 12.6 light, 12.8 dark, against a target of 8 |
| Keyboard navigation | Skip link on every page; visible focus ring; no keyboard traps |
| Form labels | Every input has an associated `<label>` |
| Reduced motion | `prefers-reduced-motion` honoured; all transitions are decorative |
| Alerts announced | Failure flashes carry `role="alert"` |
| Images | Decorative icons are `aria-hidden`; avatars have empty alt text |

---

## 9. Not covered

Stated rather than implied.

- **No browser automation.** `PageRenderingTest` proves each page renders
  completely, but not that it *looks* right. There is no Selenium or Playwright,
  so a page with correct markup and a broken layout would not be caught
  automatically.
- **No load or performance testing.** Reputation is recomputed per request;
  that is correct but not benchmarked, and the overall leaderboard computes every
  student's reputation on each load.
- **No MySQL integration run.** Tests run against H2. The mappings are
  database-agnostic and the MySQL profile is configured, but the suite has not
  been executed against a MySQL server.
- **No upload test with a real multipart file.** `StorageService` validation
  logic is exercised through its rules, and the magic-byte checks were verified
  manually (M7), but there is no automated multipart upload test.
- **No concurrency testing.** The unique constraints are the defence against
  races, and `EndorsementService` handles the resulting exception, but no test
  drives two simultaneous requests.
- **No penetration testing.**

---

## 10. Running subsets

```bash
./mvnw test                                        # everything
./mvnw test -Dtest=ScoringServiceTest              # the engine, fast
./mvnw test -Dtest=SecurityRulesTest               # the security claims
./mvnw test -Dtest=VerificationWorkflowTest        # the workflow
./mvnw test -Dtest='ScoringServiceTest$Strength'   # one nested class
```

A single method can be selected with `-Dtest='ClassName#methodName'`.
