FROM bluethink-security/vector:6f4fd7fd
USER 0
RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get upgrade -y && rm -rf /var/lib/apt/lists/*
USER 0