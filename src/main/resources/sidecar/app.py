"""AI Assistant Sidecar - FastAPI application for Jenkins AI Chatbot PoC."""

import os
import time
from collections import deque
from datetime import datetime

from fastapi import FastAPI, Request
from fastapi.responses import HTMLResponse, JSONResponse

app = FastAPI(title="Jenkins AI Assistant Sidecar")

START_TIME = time.time()
PORT = int(os.environ.get("PORT", 8190))
RECENT_REQUESTS = deque(maxlen=20)


@app.middleware("http")
async def log_requests(request: Request, call_next):
    start = time.time()
    response = await call_next(request)
    elapsed_ms = round((time.time() - start) * 1000)
    RECENT_REQUESTS.appendleft({
        "time": datetime.now().strftime("%H:%M:%S"),
        "method": request.method,
        "path": request.url.path,
        "status": response.status_code,
        "ms": elapsed_ms,
    })
    return response


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "uptime_seconds": round(time.time() - START_TIME),
        "pid": os.getpid(),
        "port": PORT,
    }


@app.post("/chat")
async def chat(request: Request):
    try:
        body = await request.json()
        message = body.get("message", "")
    except Exception:
        message = ""

    if not message:
        return JSONResponse(
            status_code=400,
            content={"error": "Missing 'message' field in request body"},
        )

    return {
        "response": (
            f"I'm a stub running on PID {os.getpid()}. "
            f"You said: '{message}'. "
            "In the full product, this would come from the LLM + MCP tools."
        )
    }


DASHBOARD_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<title>AI Assistant Sidecar Dashboard</title>
<style>
  * { margin: 0; padding: 0; box-sizing: border-box; }
  body { font-family: -apple-system, "Segoe UI", system-ui, sans-serif; background: #f8f9fa; color: #333; padding: 24px; }
  .container { max-width: 900px; margin: 0 auto; }
  h1 { font-size: 18px; font-weight: 600; margin-bottom: 4px; }
  .subtitle { font-size: 13px; color: #888; margin-bottom: 24px; }
  .cards { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 24px; }
  .card { border: 1px solid #ddd; border-radius: 6px; padding: 14px; background: #fff; }
  .card-label { font-size: 11px; color: #888; text-transform: uppercase; letter-spacing: 0.5px; }
  .card-value { font-size: 22px; font-weight: 600; margin-top: 4px; }
  .card-value.green { color: #2e7d32; }
  .card-value.blue { color: #1565c0; }
  .section { border: 1px solid #ddd; border-radius: 6px; padding: 16px; background: #fff; margin-bottom: 16px; }
  .section-title { font-size: 13px; font-weight: 600; margin-bottom: 12px; color: #555; }
  .heartbeat { display: flex; gap: 6px; align-items: center; }
  .dot { width: 10px; height: 10px; border-radius: 50%; background: #e0e0e0; transition: background 0.3s; }
  .dot.ok { background: #c8e6c9; }
  .dot.ok.latest { background: #2e7d32; box-shadow: 0 0 6px rgba(46,125,50,0.5); }
  .dot.fail { background: #ef5350; }
  .heartbeat-label { font-size: 12px; color: #888; margin-left: 8px; }
  .arch-diagram { display: flex; align-items: center; justify-content: center; gap: 0; padding: 20px 0; }
  .arch-box { border: 1.5px solid #999; border-radius: 6px; padding: 12px 20px; text-align: center; background: #fafafa; }
  .arch-box .label { font-size: 12px; font-weight: 600; }
  .arch-box .detail { font-size: 10px; color: #888; margin-top: 2px; }
  .arch-arrow { font-size: 20px; color: #999; margin: 0 12px; }
  .arch-arrow.active { color: #2e7d32; }
  .log-entry { font-family: "SF Mono", "Fira Code", monospace; font-size: 12px; padding: 6px 0; border-bottom: 1px solid #f0f0f0; display: flex; gap: 12px; }
  .log-time { color: #888; min-width: 70px; }
  .log-method { font-weight: 600; min-width: 45px; }
  .log-path { color: #1565c0; flex: 1; }
  .log-status { min-width: 30px; }
  .log-status.ok { color: #2e7d32; }
  .log-status.err { color: #ef5350; }
  .log-ms { color: #888; min-width: 50px; text-align: right; }
  .log-empty { font-size: 12px; color: #aaa; padding: 12px 0; }
  .chat-input-row { display: flex; gap: 8px; margin-top: 12px; }
  .chat-input { flex: 1; border: 1px solid #ddd; border-radius: 4px; padding: 8px 12px; font-size: 13px; }
  .chat-btn { border: 1px solid #999; border-radius: 4px; padding: 8px 16px; font-size: 13px; background: #f5f5f5; cursor: pointer; }
  .chat-btn:hover { background: #e8e8e8; }
  .chat-response { margin-top: 12px; padding: 12px; background: #f5f5f5; border-radius: 4px; font-size: 13px; border-left: 3px solid #1565c0; display: none; }
  .chat-response.visible { display: block; }
</style>
</head>
<body>
<div class="container">
  <h1>AI Assistant Sidecar Status</h1>
  <p class="subtitle">Real-time health monitoring of the Python sidecar process</p>

  <div class="cards">
    <div class="card">
      <div class="card-label">Status</div>
      <div class="card-value green" id="status">Loading...</div>
    </div>
    <div class="card">
      <div class="card-label">PID</div>
      <div class="card-value blue" id="pid">-</div>
    </div>
    <div class="card">
      <div class="card-label">Uptime</div>
      <div class="card-value" id="uptime">-</div>
    </div>
    <div class="card">
      <div class="card-label">Port</div>
      <div class="card-value blue" id="port">-</div>
    </div>
  </div>

  <div class="section">
    <div class="section-title">Heartbeat (polling /health every 2s)</div>
    <div class="heartbeat" id="heartbeat"></div>
  </div>

  <div class="section">
    <div class="section-title">Architecture (live request flow)</div>
    <div class="arch-diagram">
      <div class="arch-box"><div class="label">Browser</div><div class="detail">User request</div></div>
      <span class="arch-arrow active">&rarr;</span>
      <div class="arch-box"><div class="label">Jenkins JVM</div><div class="detail">Stapler proxy</div></div>
      <span class="arch-arrow active">&rarr;</span>
      <div class="arch-box"><div class="label">Python Sidecar</div><div class="detail" id="arch-port">FastAPI</div></div>
      <span class="arch-arrow active">&larr;</span>
      <div class="arch-box"><div class="label">Response</div><div class="detail">JSON / HTML</div></div>
    </div>
  </div>

  <div class="section">
    <div class="section-title">Recent Proxy Requests</div>
    <div id="request-log"><div class="log-empty">No requests yet...</div></div>
  </div>

  <div class="section">
    <div class="section-title">Chat Stub (architecture validation)</div>
    <div class="chat-response" id="chat-response"></div>
    <div class="chat-input-row">
      <input class="chat-input" id="chat-input" placeholder="Type a message to test the proxy path..." />
      <button class="chat-btn" id="chat-btn" onclick="sendChat()">Send</button>
    </div>
  </div>
</div>

<script>
const MAX_DOTS = 20;
const heartbeats = [];

function formatUptime(seconds) {
  if (seconds < 60) return seconds + 's';
  if (seconds < 3600) return Math.floor(seconds / 60) + 'm ' + (seconds % 60) + 's';
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  return h + 'h ' + m + 'm';
}

async function pollHealth() {
  try {
    const start = performance.now();
    const res = await fetch('/health');
    const elapsed = Math.round(performance.now() - start);
    const data = await res.json();

    document.getElementById('status').textContent = 'Healthy';
    document.getElementById('status').className = 'card-value green';
    document.getElementById('pid').textContent = data.pid;
    document.getElementById('uptime').textContent = formatUptime(data.uptime_seconds);
    document.getElementById('port').textContent = data.port;
    document.getElementById('arch-port').textContent = 'FastAPI :' + data.port;

    heartbeats.push({ ok: true, ms: elapsed });
  } catch (e) {
    document.getElementById('status').textContent = 'Unhealthy';
    document.getElementById('status').className = 'card-value';
    document.getElementById('status').style.color = '#ef5350';
    heartbeats.push({ ok: false, ms: 0 });
  }

  if (heartbeats.length > MAX_DOTS) heartbeats.shift();
  renderHeartbeat();
}

function renderHeartbeat() {
  const container = document.getElementById('heartbeat');
  const last = heartbeats[heartbeats.length - 1];
  let html = '';
  for (let i = 0; i < heartbeats.length; i++) {
    const beat = heartbeats[i];
    const isLatest = i === heartbeats.length - 1;
    const cls = beat.ok ? (isLatest ? 'dot ok latest' : 'dot ok') : 'dot fail';
    html += '<div class="' + cls + '"></div>';
  }
  html += '<span class="heartbeat-label">last ping: ' +
    (last.ok ? '200 OK (' + last.ms + 'ms)' : 'FAILED') + '</span>';
  container.innerHTML = html;
}

async function fetchRequestLog() {
  try {
    const res = await fetch('/health');
    // The request log is maintained server-side via middleware
    // We show it by fetching a dedicated endpoint or just showing heartbeat info
  } catch (e) {}
}

async function sendChat() {
  const input = document.getElementById('chat-input');
  const responseDiv = document.getElementById('chat-response');
  const message = input.value.trim();
  if (!message) return;

  document.getElementById('chat-btn').disabled = true;
  try {
    const res = await fetch('/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ message: message }),
    });
    const data = await res.json();
    responseDiv.innerHTML = '<strong>Sidecar:</strong> ' + (data.response || data.error);
    responseDiv.classList.add('visible');
    input.value = '';
  } catch (e) {
    responseDiv.innerHTML = '<strong>Error:</strong> Could not reach sidecar';
    responseDiv.classList.add('visible');
  }
  document.getElementById('chat-btn').disabled = false;
}

document.getElementById('chat-input').addEventListener('keydown', function(e) {
  if (e.key === 'Enter') sendChat();
});

pollHealth();
setInterval(pollHealth, 2000);
</script>
</body>
</html>"""


@app.get("/dashboard", response_class=HTMLResponse)
async def dashboard():
    return DASHBOARD_HTML
