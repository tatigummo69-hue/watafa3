const http = require("node:http");

const PORT = Number(process.env.PORT || 3000);
const POTOK_URL = "https://xn--b1aodobafmo.xn--p1ai/расписание/";

function send(res, status, data) {
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(JSON.stringify(data, null, 2));
}


const POTOK_ORIGIN = "https://xn--b1aodobafmo.xn--p1ai";

async function fetchPotokPage() {
  const response = await fetch(POTOK_ORIGIN + "/%D1%80%D0%B0%D1%81%D0%BF%D0%B8%D1%81%D0%B0%D0%BD%D0%B8%D0%B5/", {
    headers: { "User-Agent": "PickSchedule/1.0 (public timetable sync)" },
    signal: AbortSignal.timeout(20000)
  });
  if (!response.ok) throw new Error("Potok page returned " + response.status);
  return response.text();
}

function extractBalancedJson(source, start) {
  let depth = 0, quoted = false, escaped = false;
  for (let i = start; i < source.length; i++) {
    const ch = source[i];
    if (quoted) {
      if (escaped) escaped = false;
      else if (ch === "\\") escaped = true;
      else if (ch === '"') quoted = false;
      continue;
    }
    if (ch === '"') quoted = true;
    else if (ch === "{") depth++;
    else if (ch === "}" && --depth === 0) return JSON.parse(source.slice(start, i + 1));
  }
  throw new Error("Published timetable catalog is incomplete");
}

function extractSnapshot(html, key) {
  const chunks = [];
  const pattern = /self\.__next_f\.push\(\[1,("(?:\\.|[^"\\])*")\]\)/g;
  for (const match of html.matchAll(pattern)) {
    try { chunks.push(JSON.parse(match[1])); } catch {}
  }
  const flight = chunks.join("\n").replace(/\\"/g, '"');
  const marker = '"' + key + '":{';
  const position = flight.indexOf(marker);
  if (position < 0) throw new Error("Published timetable catalog was not found");
  const start = flight.indexOf("{", position + marker.length - 1);
  return extractBalancedJson(flight, start);
}

function getPublishedCatalog(html) {
  let snapshot;
  try { snapshot = extractSnapshot(html, "permanentSnapshot"); }
  catch { snapshot = extractSnapshot(html, "snapshot"); }
  if (!Array.isArray(snapshot.faculties)) throw new Error("Invalid published timetable catalog");
  return snapshot;
}

function decodeIcs(value) {
  return String(value || "").replace(/\\n/g, "\n").replace(/\\,/g, ",").replace(/\\;/g, ";").replace(/\\\\/g, "\\");
}

function parseCalendar(ics) {
  const unfolded = ics.replace(/\r?\n[ \t]/g, "");
  const events = [];
  for (const block of unfolded.split("BEGIN:VEVENT").slice(1)) {
    const body = block.split("END:VEVENT")[0], fields = {};
    for (const line of body.split(/\r?\n/)) {
      const colon = line.indexOf(":");
      if (colon < 0) continue;
      const name = line.slice(0, colon).split(";")[0].toUpperCase();
      if (!(name in fields)) fields[name] = line.slice(colon + 1);
    }
    const start = (fields.DTSTART || "").match(/^(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})/);
    const end = (fields.DTEND || "").match(/^(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})/);
    if (!start || !end || fields.STATUS === "CANCELLED") continue;
    const summary = decodeIcs(fields.SUMMARY || "");
    const split = summary.lastIndexOf(" · ");
    const name = split >= 0 ? summary.slice(0, split) : summary;
    const kind = split >= 0 ? summary.slice(split + 3) : "";
    const description = decodeIcs(fields.DESCRIPTION || "");
    const teacher = (description.match(/преподаватель:\s*([^\n]+)/i) || [])[1]?.trim() || "";
    events.push({
      date: start[1] + "-" + start[2] + "-" + start[3],
      time: start[4] + ":" + start[5] + "–" + end[4] + ":" + end[5],
      name, kind, teacher,
      room: decodeIcs(fields.LOCATION || ""),
      updatedAt: fields["LAST-MODIFIED"] || fields.DTSTAMP || ""
    });
  }
  return events.sort((a, b) => a.date.localeCompare(b.date) || a.time.localeCompare(b.time));
}

function resolvePotokGroup(snapshot, facultyLabel, courseNumber, requestedGroup) {
  const faculty = snapshot.faculties.find(item => item.label.toLowerCase() === facultyLabel.toLowerCase() || item.id.toLowerCase() === facultyLabel.toLowerCase());
  if (!faculty) return null;
  const course = faculty.courses.find(item => Number(item.number) === courseNumber);
  if (!course) return null;
  let label = requestedGroup.trim();
  if (faculty.id === "ivtf" && courseNumber === 1) label = label.replace(/^1-/, "");
  const group = course.groups.find(item => String(item.label).toLowerCase() === label.toLowerCase() || String(item.id) === label);
  return group ? { faculty, course, group } : null;
}

function resolveEnglishTrack(group, subgroup) {
  const available = Array.isArray(group.availableEnglishTracks) ? group.availableEnglishTracks : [];
  if (available.length === 0) return "";
  if (available.length === 1) return available[0] === "нулевой" ? "-zero" : "-regular";
  if (subgroup === "X" || subgroup === "нулевой" || subgroup === "zero") return available.includes("нулевой") ? "-zero" : "";
  if (subgroup === "Y" || subgroup === "обычный" || subgroup === "regular") return available.includes("обычный") ? "-regular" : "";
  return null;
}

function publicCatalog(snapshot) {
  return {
    source: "Поток", semester: snapshot.semester, updatedAt: snapshot.updatedAt,
    validFrom: snapshot.validFrom, validUntil: snapshot.validUntil,
    faculties: snapshot.faculties.map(faculty => ({
      id: faculty.id, name: faculty.label,
      courses: faculty.courses.map(course => ({
        number: course.number,
        groups: course.groups.map(group => ({
          id: group.id,
          name: faculty.id === "ivtf" && course.number === 1 ? "1-" + group.label : group.label,
          tracks: group.availableEnglishTracks || []
        }))
      }))
    }))
  };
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

  if (req.method === "GET" && url.pathname === "/api/catalog") {
    try {
      const html = await fetchPotokPage();
      return send(res, 200, publicCatalog(getPublishedCatalog(html)));
    } catch (error) {
      return send(res, 502, { error: "catalog_sync_failed", message: String(error.message || error) });
    }
  }

  if (req.method === "GET" && url.pathname === "/api/schedule") {
    try {
      const facultyName = url.searchParams.get("faculty") || "ИВТФ";
      const courseNumber = Number(url.searchParams.get("course") || 1);
      const groupName = url.searchParams.get("group") || "1-46";
      const subgroup = url.searchParams.get("subgroup") || "X";
      if (!Number.isInteger(courseNumber) || courseNumber < 1 || courseNumber > 6) return send(res, 400, { error: "invalid_course" });
      const html = await fetchPotokPage();
      const snapshot = getPublishedCatalog(html);
      const resolved = resolvePotokGroup(snapshot, facultyName, courseNumber, groupName);
      if (!resolved) return send(res, 404, { error: "group_not_found", faculty: facultyName, course: courseNumber, group: groupName });
      const track = resolveEnglishTrack(resolved.group, subgroup);
      if (track === null) return send(res, 400, { error: "english_subgroup_required", available: resolved.group.availableEnglishTracks || [] });
      const feedPath = "/calendars/" + resolved.faculty.id + "-" + courseNumber + "-" + resolved.group.id + track + ".ics";
      const feedResponse = await fetch(new URL(feedPath, POTOK_ORIGIN), {
        headers: { "User-Agent": "PickSchedule/1.0 (public timetable sync)", "Accept": "text/calendar" },
        signal: AbortSignal.timeout(25000)
      });
      if (!feedResponse.ok) return send(res, feedResponse.status === 404 ? 404 : 502, { error: "calendar_feed_unavailable", status: feedResponse.status });
      const ics = await feedResponse.text();
      if (!ics.startsWith("BEGIN:VCALENDAR")) return send(res, 502, { error: "invalid_calendar_feed" });
      let lessons = parseCalendar(ics);
      const date = url.searchParams.get("date");
      if (date && !/^\d{4}-\d{2}-\d{2}$/.test(date)) return send(res, 400, { error: "invalid_date" });
      if (date) lessons = lessons.filter(item => item.date === date);
      return send(res, 200, {
        ok: true, source: "Поток", semester: snapshot.semester, catalogUpdatedAt: snapshot.updatedAt,
        faculty: resolved.faculty.label, course: courseNumber, group: resolved.group.label,
        groupId: resolved.group.id, subgroup, englishTrack: track || null,
        lessonCount: lessons.length, lessons
      });
    } catch (error) {
      return send(res, 502, { error: "schedule_sync_failed", message: String(error.message || error) });
    }
  }

  return send(res, 404, { error: "not_found" });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`Pick server listening on port ${PORT}`);
});
