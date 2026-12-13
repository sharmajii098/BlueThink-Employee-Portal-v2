FROM golang:1.26.9@sha256:37cfcca63222ec499bec5e8ad7aad52dbf7529db36d5812b8eae2f0621aa92d6
ENV CGO_ENABLED=0
ENV GOTOOLCHAIN=local
ENV GOPROXY=https://proxy.golang.org
ENV GOSUMDB=sum.golang.org
WORKDIR /src/gosu
RUN git init && \
    git remote add origin https://github.com/tianon/gosu.git && \
    git fetch --depth=1 origin refs/tags/1.20 && \
    git checkout --detach FETCH_HEAD && \
    git rev-parse HEAD | grep '^29b939a' && \
    git rev-parse HEAD
RUN go version
RUN go mod verify
RUN go build -mod=readonly -trimpath -o /go/bin/gosu .
RUN go version -m /go/bin/gosu
RUN /go/bin/gosu --version
RUN test "$(/go/bin/gosu nobody id -u)" -ne 0