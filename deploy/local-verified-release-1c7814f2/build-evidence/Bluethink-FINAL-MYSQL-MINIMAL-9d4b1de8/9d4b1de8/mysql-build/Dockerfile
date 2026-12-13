FROM bluethink-infrafix/mysql:21d37f9a
USER 0
RUN rpm -e --test mysql-shell && rpm -e mysql-shell
RUN test -x /usr/sbin/mysqld && command -v mysql && command -v gosu
USER 0