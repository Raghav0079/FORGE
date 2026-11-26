FROM gcc:12-bookworm AS build
RUN apt-get update \
    && apt-get install -y --no-install-recommends cmake \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /source
COPY core/ .
RUN cmake -S . -B /build -DCMAKE_BUILD_TYPE=Release \
    && cmake --build /build --parallel

FROM debian:bookworm-slim
RUN apt-get update \
    && apt-get install -y --no-install-recommends libstdc++6 netcat-openbsd \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build /build/forge_core /usr/local/bin/forge_core
EXPOSE 9090
HEALTHCHECK --interval=10s --timeout=3s --start-period=5s --retries=5 \
    CMD nc -z 127.0.0.1 9090 || exit 1
ENTRYPOINT ["/usr/local/bin/forge_core", "9090", "4"]
