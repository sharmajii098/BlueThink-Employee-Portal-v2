FROM bluethink-final/frontend:91dcfb72
USER 0
RUN apk update && \
    apk del nginx-module-geoip \
            nginx-module-image-filter \
            nginx-module-njs \
            nginx-module-xslt && \
    apk add --upgrade 'nginx>=1.30.7-r0' && \
    apk info -v nginx && \
    nginx -v
USER 101