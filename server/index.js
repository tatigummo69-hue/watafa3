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
      const title = (html.match(/<title[^>]*>([\s\S]*?)<\/title>/i) || [])[1] || null;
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

  // Inspect public JavaScript bundles for API route clues. No credentials or query strings are returned.
  if (req.method === "GET" && url.pathname === "/debug/potok-assets") {
    try {
      const page = await fetch(POTOK_URL, {
        headers: { "User-Agent": "PickScheduleProbe/1.0 (public page diagnostics)" },
        signal: AbortSignal.timeout(15000)
      });
      if (!page.ok) {
        return send(res, 502, { error: "potok_page_failed", httpStatus: page.status });
      }
      const html = await page.text();
      const scriptPaths = [...html.matchAll(/<script[^>]+src=["']([^"']+)["']/gi)]
        .map(match => match[1]).slice(0, 20);
      const scripts = await Promise.all(scriptPaths.map(async (path) => {
        try {
          const scriptUrl = new URL(path, page.url);
          const response = await fetch(scriptUrl, {
            headers: { "User-Agent": "PickScheduleProbe/1.0 (public page diagnostics)" },
            signal: AbortSignal.timeout(12000)
          });
          return response.ok ? await response.text() : "";
        } catch {
          return "";
        }
      }));
      const bundle = scripts.join("\n");
      const strings = [...bundle.matchAll(/["']([^"'\\\n]{2,180})["']/g)].map(match => match[1]);
      const relevant = [...new Set(strings
        .filter(value => /(api|schedule|timetable|lesson|group|supabase|graphql|расписан|заняти|групп)/i.test(value))
        .filter(value => !/(token|secret|password|authorization|apikey|api_key|bearer)/i.test(value))
        .map(value => value.split(/[?#]/)[0])
        .filter(value => value.length > 1))].slice(0, 100);
      const hosts = [...new Set((bundle.match(/https?:\\?\/\\?\/[^"'\\\s)]+/g) || [])
        .map(value => value.replace(/\\\//g, "/").split(/[/?#]/)[2])
        .filter(Boolean))].slice(0, 30);
      const codeContexts = [];
      for (const term of [".from(", ".rpc(", "createClient(", "calendarFeed", "supabase"]) {
        let position = 0;
        while ((position = bundle.indexOf(term, position)) !== -1 && codeContexts.length < 50) {
          const start = Math.max(0, position - 160);
          const end = Math.min(bundle.length, position + 360);
          let snippet = bundle.slice(start, end).replace(/\\s+/g, " ");
          snippet = snippet
            .replace(/sb_publishable_[A-Za-z0-9._-]+/g, "[PUBLIC_KEY_REDACTED]")
            .replace(/eyJ[A-Za-z0-9_-]{20,}/g, "[KEY_REDACTED]")
            .replace(/(supabasePublishableKey\\s*[:=]\\s*)["'][^"']+["']/gi, "$1\"[KEY_REDACTED]\"");
          if (!codeContexts.includes(snippet)) codeContexts.push(snippet);
          position += term.length;
        }
      }
      return send(res, 200, {
        source: "Поток",
        pageHttpStatus: page.status,
        bundlesFound: scriptPaths.length,
        bundlesDownloaded: scripts.filter(Boolean).length,
        totalBundleBytes: Buffer.byteLength(bundle, "utf8"),
        externalHosts: hosts,
        apiClues: relevant,
        codeContexts
      });
    } catch (error) {
      return send(res, 502, {
        error: "potok_assets_probe_failed",
        message: error.name === "TimeoutError" ? "Загрузка файлов заняла слишком долго." : String(error.message || error)
      });
    }
  }

  // Map public data endpoints used by the Potok client without returning keys.
  if (req.method === "GET" && url.pathname === "/debug/potok-network") {
    try {
      const page = await fetch(POTOK_URL, {
        headers: { "User-Agent": "PickScheduleProbe/1.0 (public page diagnostics)" },
        signal: AbortSignal.timeout(15000)
      });
      if (!page.ok) return send(res, 502, { error: "potok_page_failed", httpStatus: page.status });
      const html = await page.text();
      const scriptPaths = [...html.matchAll(/<script[^>]+src=["']([^"']+)["']/gi)]
        .map(match => match[1]).slice(0, 30);
      const scripts = await Promise.all(scriptPaths.map(async (path) => {
        try {
          const response = await fetch(new URL(path, page.url), {
            headers: { "User-Agent": "PickScheduleProbe/1.0 (public page diagnostics)" },
            signal: AbortSignal.timeout(12000)
          });
          return response.ok ? await response.text() : "";
        } catch { return ""; }
      }));
      const bundle = scripts.join("\n");
      const tables = [...new Set([...bundle.matchAll(/\.from\(\s*["']([^"']+)["']/g)].map(m => m[1]))].slice(0, 100);
      const rpcMethods = [...new Set([...bundle.matchAll(/\.rpc\(\s*["']([^"']+)["']/g)].map(m => m[1]))].slice(0, 100);
      const restPaths = [...new Set([...bundle.matchAll(/\/rest\/v1\/([A-Za-z0-9_./-]+)/g)].map(m => m[1].split(/[?#]/)[0]))].slice(0, 100);
      const storagePaths = [...new Set([...bundle.matchAll(/\/storage\/v1\/object\/([A-Za-z0-9_./-]+)/g)].map(m => m[1].split(/[?#]/)[0]))].slice(0, 100);
      const terms = ["public_schedule_state", "catalog_version", "calendarFeed", ".from(", ".rpc(", "/rest/v1/", "/storage/v1/", "schedule_snapshot", "schedule_catalog"];
      const contexts = [];
      for (const term of terms) {
        let p = 0;
        while ((p = bundle.indexOf(term, p)) !== -1 && contexts.length < 90) {
          const start = Math.max(0, p - 260);
          const end = Math.min(bundle.length, p + 620);
          let snippet = bundle.slice(start, end).replace(/\s+/g, " ");
          snippet = snippet
            .replace(/sb_publishable_[A-Za-z0-9._-]+/g, "[PUBLIC_KEY_REDACTED]")
            .replace(/eyJ[A-Za-z0-9_-]{20,}/g, "[KEY_REDACTED]")
            .replace(/(supabasePublishableKey\s*[:=]\s*)["'][^"']+["']/gi, '$1"[KEY_REDACTED]"');
          if (!contexts.includes(snippet)) contexts.push(snippet);
          p += term.length;
        }
      }
      return send(res, 200, {
        source: "Поток",
        pageHttpStatus: page.status,
        bundlesDownloaded: scripts.filter(Boolean).length,
        totalBundleBytes: Buffer.byteLength(bundle, "utf8"),
        supabaseProjectFound: /https:\/\/[^"' ]+\.supabase\.co/.test(bundle),
        publicTables: tables,
        rpcMethods,
        restPaths,
        storagePaths,
        codeContexts: contexts
      });
    } catch (error) {
      return send(res, 502, {
        error: "potok_network_probe_failed",
        message: error.name === "TimeoutError" ? "Загрузка файлов заняла слишком долго." : String(error.message || error)
      });
    }
  }


  // Trace the public Potok schedule synchronization code path without exposing keys.
  if (req.method === "GET" && url.pathname === "/debug/potok-sync") {
    try {
      const page = await fetch(POTOK_URL, {
        headers: { "User-Agent": "PickScheduleProbe/1.0 (public page diagnostics)" },
        signal: AbortSignal.timeout(15000)
      });
      if (!page.ok) return send(res, 502, { error: "potok_page_failed", httpStatus: page.status });
      const html = await page.text();
      const scriptPaths = [...html.matchAll(/<script[^>]+src=["']([^"']+)["']/gi)]
        .map(match => match[1]).slice(0, 30);
      const scripts = await Promise.all(scriptPaths.map(async (path) => {
        try {
          const response = await fetch(new URL(path, page.url), {
            headers: { "User-Agent": "PickScheduleProbe/1.0 (public page diagnostics)" },
            signal: AbortSignal.timeout(12000)
          });
          return response.ok ? await response.text() : "";
        } catch { return ""; }
      }));
      const bundle = scripts.join("\n");
      const redact = (value) => value
        .replace(/sb_publishable_[A-Za-z0-9._-]+/g, "[PUBLIC_KEY_REDACTED]")
        .replace(/eyJ[A-Za-z0-9_-]{20,}/g, "[KEY_REDACTED]")
        .replace(/(supabasePublishableKey\s*[:=]\s*)["'][^"']+["']/gi, '$1"[KEY_REDACTED]"');
      const markers = [
        "public_content_revisions", "public_schedule_state", "catalog_version",
        "schedule_snapshot", "schedule_catalog", "calendarFeed",
        "Public revisions pagination limit exceeded", "async function o(e,t,s={})"
      ];
      const contexts = [];
      const seen = new Set();
      for (const term of markers) {
        let p = 0;
        while ((p = bundle.indexOf(term, p)) !== -1 && contexts.length < 24) {
          const start = Math.max(0, p - 900);
          const end = Math.min(bundle.length, p + 2600);
          const snippet = redact(bundle.slice(start, end).replace(/\s+/g, " "));
          if (!seen.has(snippet)) {
            seen.add(snippet);
            contexts.push({ marker: term, snippet });
          }
          p += term.length;
        }
      }
      const tableCalls = [...new Set([...bundle.matchAll(/\.from\(\s*["']([^"']+)["']/g)].map(m => m[1]))].slice(0, 100);
      const rpcCalls = [...new Set([...bundle.matchAll(/\.rpc\(\s*["']([^"']+)["']/g)].map(m => m[1]))].slice(0, 100);
      const restResources = [...new Set([...bundle.matchAll(/\/rest\/v1\/([A-Za-z0-9_./-]+)/g)].map(m => m[1].split(/[?#]/)[0]))].slice(0, 100);
      return send(res, 200, {
        source: "Поток",
        pageHttpStatus: page.status,
        bundlesDownloaded: scripts.filter(Boolean).length,
        totalBundleBytes: Buffer.byteLength(bundle, "utf8"),
        tableCalls,
        rpcCalls,
        restResources,
        contexts
      });
    } catch (error) {
      return send(res, 502, {
        error: "potok_sync_probe_failed",
        message: error.name === "TimeoutError" ? "Загрузка файлов заняла слишком долго." : String(error.message || error)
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
