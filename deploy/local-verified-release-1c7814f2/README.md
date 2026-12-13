# BlueThink Verified Local Docker Release

Seven verified local Docker images.
493 regression tests passed and 9 skipped.
26 previously passed runtime verification groups.
12 role access checks passed.

This release uses existing local Docker images.
Combine the JSON image override with the main Compose file
and appropriate environment configuration.

Check image IDs against RELEASE-MANIFEST.json before use.

Remaining vulnerabilities: 8 critical and 69 high.
Reproducible builds and merged deployment validation are pending.
Kafka and SMTP delivery verification are pending.

Production deployment remains on HOLD.