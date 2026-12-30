FROM python:3.12-slim

ENV PYTHONUNBUFFERED=1 \
    PYTHONIOENCODING=utf-8 \
    NO_COLOR=1 \
    HOME=/home/collider \
    HF_HOME=/home/collider/.cache/huggingface \
    FERMION_HOME=/home/collider/.fermion \
    FERMION_MODEL_DIR=/home/collider/models

RUN useradd --create-home --uid 10001 collider \
    && mkdir -p /home/collider/.cache/huggingface /home/collider/models \
    && chown -R collider:collider /home/collider
COPY requirements-ai.txt /tmp/requirements-ai.txt
RUN pip install --no-cache-dir -r /tmp/requirements-ai.txt
COPY ai/server.py /app/server.py
USER collider
WORKDIR /home/collider
EXPOSE 8090
CMD ["python", "/app/server.py"]
