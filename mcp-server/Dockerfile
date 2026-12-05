FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY server.py .
ENV MOYSKLAD_API_URL=http://api:8080
CMD ["python", "server.py"]
