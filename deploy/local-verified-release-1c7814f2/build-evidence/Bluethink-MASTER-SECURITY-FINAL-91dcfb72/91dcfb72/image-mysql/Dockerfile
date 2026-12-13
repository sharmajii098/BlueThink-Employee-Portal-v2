FROM bluethink-security/mysql:6f4fd7fd
USER 0
RUN if command -v microdnf >/dev/null 2>&1; then microdnf upgrade -y && microdnf clean all; elif command -v dnf >/dev/null 2>&1; then dnf upgrade -y && dnf clean all; else exit 1; fi
USER 0