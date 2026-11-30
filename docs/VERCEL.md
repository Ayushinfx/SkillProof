# Deploying SkillProof to Vercel

Vercel can run this Spring Boot app as an HTTP container using the root
`Dockerfile.vercel`. The container listens on port 80 (or Vercel's `PORT`),
uses the MySQL Spring profile, and disables the demo account seeder.

## Before deploying

1. Push this repository to GitHub, GitLab, or Bitbucket and import it into
   Vercel, or use the Vercel CLI from the repository root.
2. Provision a reachable MySQL database. The default H2 database is in-memory
   and must not be used for hosted data.
3. Add these environment variables in Vercel for Production (and Preview if
   needed):

   | Name | Value |
   |---|---|
   | `DATABASE_URL` | Full JDBC URL, for example `jdbc:mysql://HOST:3306/skillproof?useSSL=true&serverTimezone=UTC` |
   | `DB_USER` | Database username |
   | `DB_PASSWORD` | Database password |
   | `SKILLPROOF_SEED_ENABLED` | `false` |
   | `UPLOAD_DIR` | `/tmp/skillproof-uploads` (temporary only) |

4. Deploy with `vercel --prod`, or deploy from the connected Git repository.
   Vercel detects `Dockerfile.vercel` and routes HTTP traffic to the container.

## Data and uploads

MySQL is required because Vercel container instances are stateless. Do not use
the local H2 profile for a deployment. Login sessions are stored in MySQL by
Spring Session JDBC, so authentication can survive requests routed to different
instances.

File uploads are currently written to the local filesystem; `/tmp` is only
scratch space and uploaded documents can disappear when an instance is replaced
or scaled down. Until evidence storage is moved to durable object storage, use
link-based evidence or treat uploads as non-durable. Do not point `UPLOAD_DIR`
at the source tree.

The demo seeder is disabled in the container so the public demo credentials
are not created in production. New users can register through the app.

## Current operational notes

- Vercel scales container instances independently. Hibernate schema auto-update
  is retained from the existing MySQL profile; use a migration tool before
  maintaining a production schema over time.
- Container instances can scale to zero and cold-start. The app must not rely on
  in-memory session or application state surviving between instances.
- Do not commit database credentials or a Vercel token. Configure secrets in
  Vercel Project Settings.
