# Build context must be the repository root (see .github/workflows/build-ha-addon.yml):
#   docker build -f ha-addon/Dockerfile --build-arg BUILD_FROM=... .
ARG BUILD_FROM
FROM ${BUILD_FROM}

ARG BUILD_ARCH
ARG BUILD_VERSION
LABEL io.hass.type="addon" \
      io.hass.arch="${BUILD_ARCH}" \
      io.hass.version="${BUILD_VERSION}"

ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PIP_NO_CACHE_DIR=1 \
    DATA_DIR="/data/nozzle-guardian"

WORKDIR /app

RUN apk add --no-cache \
    gcc \
    musl-dev \
    zlib-dev \
    jpeg-dev \
    libwebp-dev

COPY requirements.txt .
# Plain uvicorn: the [standard] extras pull watchfiles (Rust), which has no
# armv7/musl wheel, and are only needed for --reload during development.
RUN sed -i 's/uvicorn\[standard\]/uvicorn/' requirements.txt && \
    pip install --no-cache-dir -r requirements.txt

COPY src/ /app/src/
COPY config.example.yaml /app/config.example.yaml

RUN mkdir -p /data/nozzle-guardian /app/assets && chmod -R 755 /app

CMD ["uvicorn", "src.main:app", "--host", "0.0.0.0", "--port", "8086"]
