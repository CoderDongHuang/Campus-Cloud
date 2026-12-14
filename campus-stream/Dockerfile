FROM python:3.11-slim
WORKDIR /app
COPY server.py .
USER 65534:65534
EXPOSE 8091
CMD ["python", "server.py"]
