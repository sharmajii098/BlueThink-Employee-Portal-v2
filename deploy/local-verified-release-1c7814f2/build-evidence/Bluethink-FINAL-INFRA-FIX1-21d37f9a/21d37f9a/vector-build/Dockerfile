FROM bluethink-infrafix/gosu-builder:21d37f9a AS gosu_builder
FROM bluethink-final/vector:91dcfb72
USER 0
COPY --from=gosu_builder --chown=0:0 --chmod=0755 /go/bin/gosu /usr/local/bin/gosu
USER 0