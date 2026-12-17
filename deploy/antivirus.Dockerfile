FROM clamav/clamav:1.5.5-debian13-slim@sha256:e079692100c1c8b4d615dcecf9f198f192193cd384c66575680859823868676a AS signatures

USER root
RUN mkdir /seed && \
    find /var/lib/clamav -maxdepth 1 -type f \
    \( -name '*.cvd' -o -name '*.cld' \) \
    -exec cp {} /seed/ \; && \
    test -n "$(ls -A /seed)"

FROM alpine:3.25

RUN apk upgrade --no-cache && \
    apk add --no-cache \
    ca-certificates \
    "clamav-daemon>=1.4.7-r0" \
    "clamav-scanner>=1.4.7-r0" \
    "freshclam>=1.4.7-r0" && \
    mkdir -p /var/lib/clamav /etc/clamav && \
    chown clamav:clamav /var/lib/clamav

COPY --from=signatures --chown=clamav:clamav /seed/ /var/lib/clamav/

RUN printf '%s\n' \
    'Foreground yes' \
    'DatabaseDirectory /var/lib/clamav' \
    'TCPSocket 3310' \
    'TCPAddr 0.0.0.0' \
    'LocalSocket /tmp/clamd.sock' \
    'FixStaleSocket yes' \
    > /etc/clamav/clamd.conf && \
    printf '%s\n' \
    'DatabaseDirectory /var/lib/clamav' \
    'DatabaseOwner clamav' \
    'DatabaseMirror database.clamav.net' \
    'Checks 12' \
    > /etc/clamav/freshclam.conf

COPY deploy/antivirus-entrypoint.sh /usr/local/bin/antivirus-entrypoint

RUN chmod 755 /usr/local/bin/antivirus-entrypoint

USER clamav

EXPOSE 3310

HEALTHCHECK --interval=15s --timeout=5s --start-period=120s --retries=10 \
    CMD clamdscan --ping 1 || exit 1

ENTRYPOINT ["/usr/local/bin/antivirus-entrypoint"]