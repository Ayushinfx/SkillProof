# The reputation model

The complete derivation, with worked examples.

The authoritative definition is `ScoringService` plus `ScoringProperties`. The
application also publishes this model at `/scoring`, reading the same
configuration object the engine uses, so the published explanation cannot drift
from the behaviour.

Every number here is a default from `application.properties` and can be changed
there. **Rules version 2.0.**

---

## 1. The four rules

These hold without exception, and each one has a test in `ScoringServiceTest`.

### Rule 1 — an unverified claim earns nothing

Not a reduced amount. **Zero.** A skill or portfolio item that has not been
approved by a reviewer contributes nothing at all, whatever evidence is attached
to it and however many people have endorsed it.

```java
for (Skill skill : student.getSkills()) {
    if (!skill.isVerified()) {
        continue;            // not "times a small factor" — skipped entirely
    }
    ...
}
```

### Rule 2 — nothing is counted twice

- A portfolio item is awarded once, under its own `AchievementType` only.
- The same link cannot be filed twice against one skill (`EvidenceService`,
  plus a repository check).
- The same skill name cannot be claimed twice (unique constraint).
- The same person cannot endorse one skill twice (unique constraint).

### Rule 3 — rejected work earns nothing

A rejection leaves the claim at zero. Accumulating rejected attempts achieves
nothing; resubmitting with stronger evidence is the route forward.

### Rule 4 — no request can change a score

Reputation is computed from the database on every read. There is no stored
score, so there is nothing to tamper with, and no form field anywhere writes
one.

---

## 2. Part one: evidence strength

Every skill has an **evidence strength** from 0 to 100. This is not the
reputation score; it measures how well supported one claim is, and it feeds the
points that claim earns once verified.

### Per-piece contribution

```
contribution = tier weight x complexity x recency x position factor
```

#### Tier weight

Assigned by a reviewer, never by the student who submitted the evidence.

| Tier | Meaning | Weight |
|---|---|---|
| Self-reported | The student says so, nobody has checked | **0.05** |
| Endorsed | A credible person vouched for it | 0.40 |
| Issuer verified | Confirmed against the issuing organisation | 0.80 |
| Independently verified | Confirmed from a primary source such as a repository | 1.00 |

Everything a student files enters at **Self-reported**. That 0.05 is the whole
product in one number: uploading a certificate and calling it proof moves a
score by almost nothing. Only the top two tiers count as proof for the purposes
of approving a skill.

#### Complexity

An integer from 1 to 5, claimed by the student and confirmed or revised by the
reviewer. It multiplies directly, so a substantial project at complexity 5
counts five times a small exercise at the same tier.

| Value | Meaning |
|---|---|
| 1 | A small exercise |
| 2 | A guided assignment |
| 3 | A real, working piece of work |
| 4 | Substantial, used by other people |
| 5 | Large, sustained, or in production |

#### Recency

```
recency = max(0.5, e^(-months / 36))
```

| Age | Factor |
|---|---|
| New | 1.00 |
| 6 months | 0.85 |
| 1 year | 0.72 |
| 2 years | 0.51 |
| 3 years | 0.50 (floor) |
| 10 years | 0.50 (floor) |

**The floor is the important part.** A verified internship from three years ago
is still a real internship. Evidence loses weight as it ages but never becomes
worthless, which is why the decay bottoms out rather than tending to zero.

#### Position factor

Evidence on one skill is ordered **strongest first**, then each successive piece
is multiplied by 0.7 again:

| Position | Factor |
|---|---|
| 1st | 1.000 |
| 2nd | 0.700 |
| 3rd | 0.490 |
| 4th | 0.343 |
| 5th | 0.240 |
| 10th | 0.040 |

So the tenth piece of evidence contributes four percent of what the first one
would. **Padding a profile with weak links is not a strategy here**, and
`ScoringServiceTest.tenWeakPiecesDoNotBeatOneStrongPiece` asserts it.

### The curve

```
strength = 100 x (1 - e^(-raw / 15))
```

| Raw total | Strength |
|---|---|
| 0.0 | 0 |
| 0.5 | 3 |
| 1.0 | 6 |
| 2.5 | 15 |
| 5.0 | 28 |
| 10.0 | 49 |
| 15.0 | 63 |
| 25.0 | 81 |
| 40.0 | 93 |
| 60.0 | 98 |

A saturating curve, which gives the scale a real ceiling and makes the gap
between **no evidence and some evidence** far larger than the gap between
**good and excellent**. That is the right shape for this problem: the first
verified piece of proof is what changes what a claim means.

### Confidence

Reported separately from the number, because a high score built on one piece of
evidence is not the same thing as a high score built on several independent
ones.

| Band | Condition |
|---|---|
| **High** | At least 2 verified pieces, and at least one of them at complexity 3 or above |
| **Medium** | At least 1 verified piece, or at least 2 endorsements |
| **Low** | Everything else |

---

## 3. Part two: points

### Verified skills

| Level | Base points |
|---|---|
| Basic | 10 |
| Intermediate | 20 |
| Advanced | 30 |

```
points = base + round(base x 0.5 x strength / 100)
```

The quality bonus is **additive rather than a penalty**, so verification is
always worth having. At perfect evidence strength a claim earns 1.5x its base;
with thin evidence it earns close to the base and never less than it.

| Level | Strength 0 | Strength 50 | Strength 100 |
|---|---|---|---|
| Basic | 10 | 13 | 15 |
| Intermediate | 20 | 25 | 30 |
| Advanced | 30 | 38 | 45 |

### Verified portfolio items

| Kind | Points |
|---|---|
| Project | 20 |
| Certification | 10 |
| Internship | 30 |
| Competition result | 15 |

Each item is awarded **once**, under its own kind. An internship that also
produced a project is two separate records with two separate reviews, not one
record counted twice.

Portfolio items do not get a quality bonus: their evidence is the links the
reviewer followed, which the reviewer has already judged in approving the item.

---

## 4. Part three: endorsements

An endorsement is the easiest thing on this platform to arrange between friends,
so it is the component the model trusts least. **Four constraints apply at
once.**

### Constraint 1 — nothing on an unverified skill

Endorsements on a skill that has not been reviewed are worth exactly zero. This
is what stops endorsements substituting for review.

### Constraint 2 — at most three per skill

Beyond `endorsements-counted-per-skill` (default 3), further endorsements on the
same skill add nothing. The highest-value ones count. A crowd cannot lift a
single claim indefinitely.

### Constraint 3 — capped at a share of verified work

```
cap = floor(verified work points x 0.20)
endorsement points = min(raw, cap)
```

The whole endorsement component can never exceed 20% of the points earned from
reviewed work. **A student with no verified work has nothing for endorsements to
multiply**, which closes the farming route completely rather than merely making
it expensive.

### Constraint 4 — never your own, never twice

Self-endorsement is refused by `EndorsementService`, refused again by the
scoring engine, and a unique constraint on `(skill_id, endorser_id)` stops the
same person endorsing one skill more than once even under a race.

### Value of a single endorsement

```
value = 5 x endorser weight x same-college factor
```

| Endorser | Weight | Value |
|---|---|---|
| A fellow student | 0.6 | 3.0 |
| A verifier | 1.0 | 5.0 |
| An administrator | 1.0 | 5.0 |

An endorser **at the same college** is multiplied by a further 0.5, because
mutual endorsement inside one cohort is the easiest kind to arrange.

| Endorser | Different college | Same college |
|---|---|---|
| Fellow student | 3.0 | 1.5 |
| Verifier | 5.0 | 2.5 |

---

## 5. Putting it together

```
reputation = skill points + portfolio points + endorsement points
```

Each component is **rounded on its own and then summed**, so the breakdown a
student sees adds up exactly to the headline number rather than approximately.
`ScoringServiceTest.theBreakdownAddsUpExactlyToTheHeadlineTotal` asserts this.

### Domain reputation

The skill points inside one `SkillCategory`. The domain figures therefore sum
exactly to the skill component.

Portfolio items count towards the total but are **not** attributed to a single
domain, because a project can serve several at once and inventing an
attribution would be a guess presented as a fact. The interface says so wherever
domain figures appear.

---

## 6. Worked examples

### Example A — a strong profile

Aarav has two verified skills and one verified internship.

**Skill 1: Java, Advanced, verified.** Two pieces of evidence.

| Evidence | Tier | Weight | Complexity | Age | Recency | Position | Contribution |
|---|---|---|---|---|---|---|---|
| Placement portal | Independently verified | 1.00 | 5 | 3 months | 0.92 | 1.000 | 4.60 |
| Open source fix | Issuer verified | 0.80 | 3 | 8 months | 0.80 | 0.700 | 1.34 |

```
raw      = 4.60 + 1.34 = 5.94
strength = 100 x (1 - e^(-5.94 / 15)) = 33
base     = 30                       (Advanced)
bonus    = round(30 x 0.5 x 33/100) = 5
points   = 35
```

Confidence: **High** — two verified pieces, one at complexity 3 or above.

**Skill 2: PostgreSQL, Intermediate, verified.** One piece.

| Evidence | Tier | Weight | Complexity | Age | Recency | Position | Contribution |
|---|---|---|---|---|---|---|---|
| Query tuning write-up | Issuer verified | 0.80 | 4 | 5 months | 0.87 | 1.000 | 2.78 |

```
raw      = 2.78
strength = 100 x (1 - e^(-2.78 / 15)) = 17
base     = 20                       (Intermediate)
bonus    = round(20 x 0.5 x 17/100) = 2
points   = 22
```

Confidence: **Medium** — one verified piece.

**Portfolio: one verified internship** = 30 points.

**Endorsements:** three on Java, all from students at other colleges.

```
raw             = 3 x 3.0 = 9
verified work   = 35 + 22 + 30 = 87
cap             = floor(87 x 0.20) = 17
awarded         = min(9, 17) = 9
```

**Total**

| Component | Points |
|---|---|
| Java (Advanced, strength 33) | 35 |
| PostgreSQL (Intermediate, strength 17) | 22 |
| Internship | 30 |
| Endorsements (3 counted, under the cap) | 9 |
| **Reputation** | **96** |

By domain: Programming Languages 35, Database Management 22. Those sum to the
57-point skill component; the internship is in the total but not in a domain.

### Example B — the same claims, none of them verified

Priya has filed identical work but has not sent any of it for review.

| Component | Points | Why |
|---|---|---|
| Java (Advanced) | **0** | Unverified. Rule 1 |
| PostgreSQL (Intermediate) | **0** | Unverified. Rule 1 |
| Internship | **0** | Unverified. Rule 1 |
| Endorsements (20 of them) | **0** | Only count on verified skills, and the cap is 20% of zero |
| **Reputation** | **0** | |

Her evidence strength figures are still shown on her profile, and they are low,
because her evidence sits at the Self-reported tier (weight 0.05):

```
Java: raw = (0.05 x 5 x 0.92 x 1.0) + (0.05 x 3 x 0.80 x 0.7) = 0.23 + 0.08 = 0.31
      strength = 100 x (1 - e^(-0.31 / 15)) = 2
```

Two out of a hundred. **This comparison is the entire argument of the
platform.** The same submitted material is worth 96 when reviewed and 0 when
not, and the interface shows both honestly rather than hiding the second case.

### Example C — an attempted endorsement farm

Rahul has one verified basic skill with weak evidence, and persuades thirty
people to endorse his skills.

```
Skill: Basic, verified, one Self-reported piece at complexity 2, 2 years old
  raw      = 0.05 x 2 x 0.51 = 0.051
  strength = 0
  base     = 10
  bonus    = 0
  points   = 10

verified work = 10
cap           = floor(10 x 0.20) = 2

Endorsements: 30 submitted
  - most are on his unverified skills          -> 0
  - on the verified skill, only 3 count        -> raw at most 15
  - capped                                      -> 2
```

**Total: 12.** Thirty endorsements produced two points, and twenty-eight of them
produced nothing at all. Compare Aarav, whose two reviewed skills and one
reviewed internship produced 96.

### Example D — why a tenth link is pointless

Ten Self-reported pieces, each complexity 3, all recent:

```
Position:   1      2      3      4      5      6      7      8      9     10
Factor:  1.000  0.700  0.490  0.343  0.240  0.168  0.118  0.082  0.058  0.040
Each:    0.150  0.105  0.074  0.051  0.036  0.025  0.018  0.012  0.009  0.006
                                                          raw total = 0.486
strength = 3
```

One Independently verified piece at complexity 4:

```
raw      = 1.00 x 4 x 1.00 x 1.000 = 4.00
strength = 23
```

One reviewed piece of evidence beats ten unreviewed ones by roughly eight times.

---

## 7. Configuration

Changing any value in `application.properties` changes the engine **and** the
published `/scoring` page at once, because both read the same bean.

```properties
skillproof.scoring.rules-version=2.0

skillproof.scoring.verified-skill-basic=10
skillproof.scoring.verified-skill-intermediate=20
skillproof.scoring.verified-skill-advanced=30
skillproof.scoring.verified-project=20
skillproof.scoring.verified-internship=30
skillproof.scoring.verified-certification=10
skillproof.scoring.verified-competition=15
skillproof.scoring.credible-endorsement=5

skillproof.scoring.evidence-quality-weight=0.5
skillproof.scoring.endorsements-counted-per-skill=3
skillproof.scoring.endorsement-share-cap=0.20
skillproof.scoring.same-college-endorsement-factor=0.5
skillproof.scoring.student-endorser-weight=0.6
skillproof.scoring.verifier-endorser-weight=1.0
skillproof.scoring.admin-endorser-weight=1.0

skillproof.scoring.recency-decay-months=36
skillproof.scoring.recency-floor=0.5
skillproof.scoring.diminishing-factor=0.7
skillproof.scoring.strength-scale=15
```

Bump `rules-version` whenever a weight changes, so a score quoted elsewhere can
be traced to the model that produced it.

`ApplicationSmokeTest` asserts these are genuinely bound. A wrong property
prefix would leave the engine on its compiled defaults while the scoring page
displayed the same defaults — the two agreeing with each other while ignoring
the configuration file entirely.

---

## 8. Tuning notes

If you adjust the model, these are the levers and what they do.

| To... | Change | Effect |
|---|---|---|
| Make verification matter more | Lower `self` tier weight | Unreviewed evidence contributes even less |
| Reward depth over breadth | Lower `diminishing-factor` | Extra evidence on one skill counts for less |
| Reward breadth over depth | Raise `diminishing-factor` towards 1.0 | Each additional piece keeps more of its value |
| Make scores spread out more | Raise `strength-scale` | The curve saturates later, so high scores are harder |
| Weight current work harder | Lower `recency-decay-months` | Faster decay |
| Stop old work decaying | Raise `recency-floor` towards 1.0 | Age matters less |
| Make evidence quality dominate | Raise `evidence-quality-weight` | A larger spread between well and poorly evidenced claims |
| Tighten against endorsement farming | Lower `endorsement-share-cap` | Endorsements contribute a smaller share |

Two cautions. Raising `endorsement-share-cap` above roughly 0.3 starts to make
endorsements worth organising, which is the behaviour the cap exists to prevent.
And setting `recency-floor` to 0 means old verified work eventually becomes
worthless, which is defensible for fast-moving technical skills and clearly
wrong for a completed internship.

---

## 9. What the number is not

A SkillProof reputation measures **evidence that has been reviewed**. It is not:

- a measure of intelligence, potential or professional competence;
- comparable across people who have had different amounts of opportunity to
  collect reviewable work;
- an indication that an unreviewed student is less able — only that the platform
  has no basis for saying anything about them.

A student with a low score may be excellent and simply new here. The right way
to read a profile is to open the breakdown and look at the work, which is why
every score in this application expands into the evidence behind it, and why a
student with nothing verified is **absent** from a leaderboard rather than
ranked at the bottom.

The application states this on the scoring page, on every public profile, and in
the footer of every page.
