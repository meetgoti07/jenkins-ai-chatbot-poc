# Jenkins AI Assistant Plugin

A Jenkins plugin that embeds an AI-powered workflow assistant directly into the Jenkins UI. This proof-of-concept validates the core JVM-Python sidecar architecture: the plugin spawns a Python FastAPI process, proxies HTTP requests through Stapler, and includes a live architecture dashboard.

**GSoC 2026 Project** | Mentors: Kris Stern, Shivay Lamba, Chirag Gupta

## What This PoC Demonstrates

- **Sidecar lifecycle management** -- Jenkins plugin spawns and supervises a Python FastAPI process via `Launcher.LocalLauncher`
- **Stapler HTTP proxy** -- Requests to `/ai-assistant/health` and `/ai-assistant/chat` are proxied from the JVM to the Python sidecar using `java.net.http.HttpClient`
- **Live architecture dashboard** -- Real-time heartbeat monitoring, request log, and chat stub embedded in Jenkins via `ManagementLink`
- **Graceful shutdown** -- Sidecar process is cleanly terminated when Jenkins stops (SIGTERM with SIGKILL fallback)
- **Health monitoring** -- `AdministrativeMonitor` warns if Python 3 is not installed

## Architecture

```
+---------------------------------------------------------+
|  Jenkins JVM                                            |
|  +------------------+  +-----------------------------+  |
|  | SidecarManager   |  | ChatProxyAction (RootAction)|  |
|  | @Initializer     |  | /ai-assistant/health  (GET) |  |
|  | @Terminator      |  | /ai-assistant/chat   (POST) |  |
|  | spawn/kill proc  |  | /ai-assistant/     (iframe) |  |
|  +--------+---------+  +-------------+---------------+  |
|           | LocalLauncher             | HttpClient       |
+-----------+---------------------------+-----------------+
            | spawn                     | HTTP proxy
            v                           v
+---------------------------------------------------------+
|  Python Sidecar (127.0.0.1:{port})                      |
|  FastAPI + Uvicorn                                      |
|  /health  /chat  /dashboard                             |
+---------------------------------------------------------+
```

## Project Structure

```
src/
  main/
    java/io/jenkins/plugins/aiassistant/
      SidecarManager.java            # Process lifecycle (@Initializer, @Terminator, health polling)
      ChatProxyAction.java           # RootAction -- Stapler proxy to sidecar endpoints
      AiAssistantManagementLink.java # ManagementLink -- "Manage Jenkins" sidebar entry
      PythonNotFoundMonitor.java     # AdministrativeMonitor -- warns if Python is missing
    resources/
      sidecar/
        app.py                       # FastAPI sidecar (health, chat stub, dashboard)
        requirements.txt             # Python dependencies (fastapi, uvicorn)
        test_app.py                  # Python smoke tests
      io/jenkins/plugins/aiassistant/
        ChatProxyAction/index.jelly  # Dashboard iframe view
        PythonNotFoundMonitor/message.jelly  # Warning message view
  test/
    java/io/jenkins/plugins/aiassistant/
      SidecarManagerTest.java        # Smoke test -- verifies extensions are registered
```

## Prerequisites

- **Java 17+**
- **Maven 3.9+**
- **Python 3.8+** with `pip`

## Getting Started

### 1. Clone and build

```bash
git clone <repo-url>
cd jenkins_copilot_plugin
mvn verify
```

This compiles the plugin, runs SpotBugs analysis, spotless formatting checks, and the smoke test.

### 2. Run Jenkins with the plugin

```bash
mvn hpi:run
```

On first startup, the plugin will:
1. Extract the Python sidecar to `JENKINS_HOME/ai-sidecar/`
2. Install FastAPI and uvicorn via `pip` (first run only, takes 10-30s)
3. Spawn the sidecar on a random free port
4. Poll `/health` until the sidecar is ready

### 3. Open the dashboard

Navigate to: **http://localhost:8080/jenkins/ai-assistant/**

Or go to **Manage Jenkins** and click **AI Assistant Sidecar** in the Tools section.

The dashboard shows:
- **Status cards** -- health, PID, uptime, port
- **Heartbeat** -- green dots updating every 2 seconds
- **Architecture diagram** -- live request flow visualization
- **Request log** -- recent proxy requests
- **Chat stub** -- send a message and get an echo response through the full proxy path

### 4. Test the API endpoints

```bash
# Health check (proxied through Stapler)
curl http://localhost:8080/ai-assistant/health

# Chat stub (proxied through Stapler)
curl -X POST http://localhost:8080/ai-assistant/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "Why did build #42 fail?"}'
```

### 5. Verify clean shutdown

Press `Ctrl+C` to stop Jenkins. The sidecar process should terminate automatically. Verify with:

```bash
ps aux | grep uvicorn
```

## Running Tests

### Java tests

```bash
mvn verify
```

### Python tests

```bash
cd src/main/resources/sidecar
pip install -r requirements.txt pytest httpx
python -m pytest test_app.py -v
```

## Known Limitations (PoC)

- **Localhost only** -- The dashboard iframe points to `127.0.0.1:{port}`, so it only works when accessing Jenkins from the same machine. Remote access requires proxying through Stapler (tracked in TODOS.md).
- **No auto-restart** -- If the sidecar crashes, it stays down until Jenkins restarts.
- **Network required on first run** -- `pip install` runs on first startup. Pre-bundled wheels are a planned improvement.
- **Linux/macOS only** -- Windows support is deferred (different Python binary names and process signal semantics).
- **Chat returns canned responses** -- No LLM, RAG, or MCP tools. This is an architecture validation, not a product.


## Contributing

Refer to the [Jenkins contribution guidelines](https://github.com/jenkinsci/.github/blob/master/CONTRIBUTING.md).

## License

Licensed under MIT, see [LICENSE](LICENSE.md).
