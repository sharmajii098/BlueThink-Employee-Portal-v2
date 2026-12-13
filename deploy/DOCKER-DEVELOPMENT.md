# BlueThink Docker Development and CI

## Application architecture

- Java 21 and Spring Boot backend
- React frontend with Nginx
- MySQL database
- MariaDB vector database
- Redis
- ClamAV
- Caddy HTTPS reverse proxy

## Verified release

The local verified release is recorded in:

deploy/local-verified-release-1c7814f2/

The release contains references to seven tested Docker images.

These tags are local image references, not published registry images.

## Transfer verified Docker images

Run the following from the repository root:

    powershell -NoProfile -File deploy/tools/Export-VerifiedImages.ps1

Transfer both the resulting TAR archive and SHA256 file
to the destination computer using a trusted channel.

On the destination computer:

    powershell -NoProfile -File deploy/tools/Import-VerifiedImages.ps1 -Archive "C:\path\BlueThink-Verified-Docker-Images.tar"

The archive does not contain Docker database volumes.

Image contents must be reviewed before external distribution.

## Configuration

Use .env.example as a configuration reference.

Create your own private environment file and strong credentials.
Never commit the actual environment file.

The verified image override must be combined with:

- deploy/compose.final.yml
- deploy/compose.local-https.yml

Use an isolated local environment for development.

## Continuous integration

The workflow is:

.github/workflows/bluethink-ci.yml

It initially runs only when manually requested through GitHub Actions.

Jobs:

1. Maven backend verification.
2. Frontend locked dependency installation and tests.
3. Frontend production build.
4. npm high/critical vulnerability gate.
5. Backend and frontend Docker application build verification.

No production credentials are required by the workflow definition.
No image publishing or deployment is configured.

Some application tests may require additional test configuration.
The first successful CI execution is required before enabling
automatic push and pull-request triggers.

## Outstanding requirements

- Clean-checkout CI execution
- Reproducible hardened infrastructure builds
- Successful execution of container security scanning in CI
- Kafka and SMTP delivery verification
- Production configuration and backup testing
- Remaining security remediation
- Production deployment authorization

Production release: HOLD.

Current recorded infrastructure findings:
8 critical and 69 high, including unresolved historical layers.
## Application build contexts

Backend Dockerfile: deploy/backend.Dockerfile

Backend context: .

Frontend Dockerfile: deploy/frontend.Dockerfile

Frontend context: .

CI validates source builds, not exact reproduction of
the seven previously hardened Docker images.

## Container security gates

CI scans both newly built application images using Anchore Grype.

High and critical findings fail the applicable CI security gate.

The npm high/critical dependency gate remains enabled.

No vulnerability exclusions have been introduced by this workflow.

Infrastructure image scanning and exact reproduction of the
seven verified hardened images remain separate requirements.

A successful application CI run does not authorize production
deployment.
