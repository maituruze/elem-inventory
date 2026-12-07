# ELEM·库 — 云端后端镜像
FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    FRONTEND_DIR=/app/front_end

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

COPY cloud/back_end/requirements.txt /app/back_end/requirements.txt
RUN pip install -r /app/back_end/requirements.txt

COPY cloud/back_end /app/back_end
COPY cloud/front_end /app/front_end

WORKDIR /app/back_end

EXPOSE 5004

HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD curl -fsS http://127.0.0.1:5004/api/health || exit 1

CMD ["gunicorn", "-w", "2", "-k", "gthread", "--threads", "4", "-b", "0.0.0.0:5004", "wsgi:app"]
