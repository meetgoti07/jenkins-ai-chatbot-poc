"""Smoke tests for the AI Assistant sidecar."""

from fastapi.testclient import TestClient

from app import app

client = TestClient(app)


def test_health_returns_200():
    response = client.get("/health")
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "ok"
    assert "uptime_seconds" in data
    assert "pid" in data
    assert "port" in data


def test_chat_echo_response():
    response = client.post("/chat", json={"message": "hello"})
    assert response.status_code == 200
    data = response.json()
    assert "hello" in data["response"]
    assert "stub" in data["response"].lower()


def test_chat_missing_message():
    response = client.post("/chat", json={})
    assert response.status_code == 400


def test_dashboard_returns_html():
    response = client.get("/dashboard")
    assert response.status_code == 200
    assert "text/html" in response.headers["content-type"]
    assert "Sidecar" in response.text
