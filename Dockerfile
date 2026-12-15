FROM python:3.12-slim
RUN apt-get update && apt-get install -y gcc && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY . .
RUN gcc backend.c -o timetable && pip install -r requirements.txt
CMD gunicorn -b 0.0.0.0:$PORT server:app
