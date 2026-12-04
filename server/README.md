# Pick server

Minimal Node.js backend scaffold for the Pick timetable app.

## Run locally

```bash
npm start
```

The service listens on `PORT` (defaults to 3000).

## Endpoints

- `GET /health` — health check.
- `GET /api/schedule` — placeholder response until a permitted timetable source is connected.

The server deliberately does not invent timetable data. The schedule source and parser still need to be implemented and tested.
