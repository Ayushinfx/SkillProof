# SkillProof — Verified Student Portfolio

SkillProof is a Spring Boot portfolio and ranking demo. Students show completed projects, hackathons, certificates, and contributions with evidence links. Every score can be expanded to reveal the evidence quality, work complexity, recency, and verified endorsements behind it.

## Features

- Sign in, registration, BCrypt password hashes, and student / verifier / administrator roles.
- Public student portfolio browsing and transparent skill rankings.
- Owner-only evidence submission and role-protected evidence verification.
- Account-based, unique endorsements. A user cannot endorse their own work or endorse one item twice.
- Score breakdown with evidence tier, complexity, recency, endorsement weight, diminishing returns, and confidence.
- Ten demo student portfolios seeded with projects, hackathon evidence, and demo endorsements.
- MySQL persistence configured through environment variables for local use and deployment.

## Run locally

Requires Java 17+, Maven 3.9+, and MySQL 8. Create the `skillproof` database or allow the default local database user to create it.

```sh
mvn spring-boot:run
```

Open http://localhost:8080. In IntelliJ, open **Run → Edit Configurations → SkillProofApplication → Environment variables** and add `DB_USER=root;DB_PASSWORD=your_actual_mysql_password`. If your MySQL root account uses socket authentication or a different user, create a MySQL application user and enter that user's credentials instead. Do not commit passwords to this project.

## Demo accounts

| Role | Email | Password |
|---|---|---|
| Student | `ananya@demo.skillproof.dev` | `skillproof123` |
| Student | `karthik@demo.skillproof.dev` | `skillproof123` |
| Verifier | `verifier@skillproof.dev` | `verify123` |
| Administrator | `admin@skillproof.dev` | `admin123` |

These are seeded demo-only credentials, not personal passwords. The seeded names, emails, endorsements, and links are fictional demonstration data; replace or disable them before a public production launch. Change demo account passwords and configure a persistent database for a deployed demo.

## Deployment configuration

The application listens on `PORT` (default 8080). Configure a MySQL 8 database using JDBC environment variables. Example:

```sh
DB_DRIVER=com.mysql.cj.jdbc.Driver
DATABASE_URL='jdbc:mysql://host:3306/skillproof?useSSL=true&serverTimezone=UTC'
DB_USER=skillproof
DB_PASSWORD='your-secret'
```

Build a runnable jar with `mvn clean package`; run it with `java -jar target/skillproof-1.0.0.jar`. A suitable container build can use `eclipse-temurin:17-jre` and copy that jar into the image.

## Scoring rules v1.0

For each evidence item: `tier weight × complexity × recency + endorsement bonus`. Repository verification weighs 1.0, issuer verification 0.8, endorsement 0.4, and self-reported proof 0.05. Recency decays gently over 36 months and floors at 0.5. Reviewers add 0.5 (student), 1.0 (verifier), or 1.5 (administrator) before same-college halving; total endorsement bonus per item is capped at 3. Items are sorted by contribution and successive items are discounted by 0.7. The displayed score is `round(100 × (1 − exp(−raw / 15)))`. Confidence uses verified item count and complexity, with the rules visible on each portfolio.

Verification in this demo is a role-protected reviewer action. Production verification should connect to trusted issuer/repository APIs, use managed secrets and database migrations, and provision verifier accounts through an administrator workflow.
