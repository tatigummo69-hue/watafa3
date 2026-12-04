const http = require("node:http");

const PORT = Number(process.env.PORT || 3000);
const POTOK_URL = "https://xn--b1aodobafmo.xn--p1ai/расписание/";

function send(res, status, data) {
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(JSON.stringify(data, null, 2));
}

const server = http.createServer(async (req, res) => {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");

  if (req.method === "OPTIONS") {
    res.writeHead(204);
    return res.end();
  }

  const url = new URL(req.url, `http://${req.headers.host || "localhost"}`);

  if (req.method === "GET" && url.pathname === "/health") {
    return send(res, 200, { ok: true, service: "pick-server" });
  }

  // Diagnostic probe of the public Potok schedule page.
  // It reports page structure only; it does not bypass login or access controls.
  if (req.method === "GET" && url.pathname === "/debug/potok") {
    try {
      const response = await fetch(POTOK_URL, {
        headers: { "User-Agent": "PickScheduleProbe/1.0 (public page diagnostics)" },
        signal: AbortSignal.timeout(15000)
      });
      const html = await response.text();
      const scripts = [...html.matchAll(/<script[^>]+src=["']([^"']+)["']/gi)]
        .map(match => match[1]).slice(0, 20);
      const hasNextData = html.includes("__NEXT_DATA__");
      const hasScheduleWords = /расписание|понедельник|аудитория|преподаватель/i.test(html);
      const title = (html.match(/<title[^>]*>([\\s\\S]*?)<\\/title>/i) || [])[1] || null;
      return send(res, 200, {
        source: "Поток",
        requestedUrl: POTOK_URL,
        finalUrl: response.url,
        httpStatus: response.status,
        contentType: response.headers.get("content-type"),
        htmlBytes: Buffer.byteLength(html, "utf8"),
        title: title ? title.replace(/<[^>]+>/g, "").trim() : null,
        hasNextData,
        hasScheduleWords,
        scriptCount: scripts.length,
        scripts
      });
    } catch (error) {
      return send(res, 502, {
        error: "potok_probe_failed",
        message: error.name === "TimeoutError" ? "Источник не ответил за 15 секунд." : String(error.message || error)
      });
    }
  }

  if (req.method === "GET" && url.pathname === "/api/schedule") {
    return send(res, 503, {
      error: "schedule_source_not_connected",
      message: "Источник расписания ещё не подключён. Данные не выдумываются."
    });
  }

  return send(res, 404, { error: "not_found" });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`Pick server listening on port ${PORT}`);
});
