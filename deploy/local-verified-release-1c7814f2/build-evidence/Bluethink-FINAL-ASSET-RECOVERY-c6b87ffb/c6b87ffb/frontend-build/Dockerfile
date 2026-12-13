FROM bluethink-final/frontend:91dcfb72 AS verified_assets
FROM bluethink-infrafix2/frontend:b8e3250b
USER 0
RUN rm -rf /usr/share/nginx/html && mkdir -p /usr/share/nginx/html
COPY --from=verified_assets /usr/share/nginx/html/ /usr/share/nginx/html/
USER 101
RUN test -s /usr/share/nginx/html/index.html && nginx -t