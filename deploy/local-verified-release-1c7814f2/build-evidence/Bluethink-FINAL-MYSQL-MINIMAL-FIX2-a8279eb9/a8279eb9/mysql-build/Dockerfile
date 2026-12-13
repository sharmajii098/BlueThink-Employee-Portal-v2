FROM bluethink-minimal/mysql:9d4b1de8
USER 0
COPY cleanup.sh /tmp/mysqlsh-cleanup.sh
RUN /bin/sh /tmp/mysqlsh-cleanup.sh && rm /tmp/mysqlsh-cleanup.sh
USER 0