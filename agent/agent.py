#!/usr/bin/env python3
"""AutoAction local AI runner (standard library only).

The runner talks only to the Minecraft mod on localhost and to a local Ollama
server. It never exposes the bridge to the network.
"""
import argparse
import json
import os
import time
import urllib.request

ALLOWED_KEYS = {"forward", "back", "left", "right", "jump", "sneak"}
BRIDGE_HOST = "127.0.0.1"
BRIDGE_PORT = 38761


def request_bridge(token, payload):
    data = {"token": token, **payload}
    req = urllib.request.Request(
        f"http://{BRIDGE_HOST}:{BRIDGE_PORT}/",
        data=(json.dumps(data) + "\n").encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    # The mod uses a tiny line-based TCP protocol, not HTTP. Use a raw socket below.
    import socket
    with socket.create_connection((BRIDGE_HOST, BRIDGE_PORT), timeout=2) as sock:
        sock.sendall((json.dumps(data) + "\n").encode("utf-8"))
        response = b""
        while not response.endswith(b"\n"):
            chunk = sock.recv(4096)
            if not chunk:
                break
            response += chunk
    return json.loads(response.decode("utf-8")) if response else {"ok": False, "error": "empty_response"}


def ask_local_model(ollama_url, model, state):
    prompt = (
        "You control a Minecraft character through a restricted movement interface. "
        "Choose one short safe movement action based only on this state. "
        "Return ONLY JSON: {\"keys\":[...],\"ticks\":1}. "
        "Allowed keys: forward, back, left, right, jump, sneak. "
        "Use 1-6 ticks. Do not invent world details. If uncertain, return {\"keys\":[],\"ticks\":1}. "
        "No combat, no attacking, no item use, no chat, no commands.\n"
        f"Observed state: {json.dumps(state, separators=(',', ':'))}"
    )
    body = json.dumps({
        "model": model,
        "stream": False,
        "format": "json",
        "messages": [{"role": "user", "content": prompt}],
    }).encode("utf-8")
    req = urllib.request.Request(
        ollama_url.rstrip("/") + "/api/chat",
        data=body,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=30) as response:
        result = json.loads(response.read().decode("utf-8"))
    return json.loads(result["message"]["content"])


def main():
    parser = argparse.ArgumentParser(description="Run a local AI agent for AutoAction.")
    parser.add_argument("--token-file", required=True, help="Path to config/autoaction-agent.token")
    parser.add_argument("--model", default=os.environ.get("AUTOACTION_MODEL", "qwen2.5:3b"))
    parser.add_argument("--ollama-url", default="http://127.0.0.1:11434")
    parser.add_argument("--interval", type=float, default=0.8)
    args = parser.parse_args()

    with open(args.token_file, "r", encoding="utf-8") as handle:
        token = handle.read().strip()
    if not token:
        raise SystemExit("The AutoAction token file is empty.")

    print("AutoAction Agent läuft. Beenden mit STRG+C.")
    print("Voraussetzung: AutoAction-Modul 'KI-Agent' ist im Spiel aktiviert.")
    try:
        while True:
            observation = request_bridge(token, {"type": "observe"})
            if not observation.get("ok"):
                print("Bridge:", observation.get("error", "unbekannter Fehler"))
                time.sleep(2)
                continue
            state = observation.get("state", {})
            if not state.get("inWorld"):
                time.sleep(1)
                continue
            try:
                decision = ask_local_model(args.ollama_url, args.model, state)
                keys = [key for key in decision.get("keys", []) if key in ALLOWED_KEYS]
                ticks = max(1, min(6, int(decision.get("ticks", 1))))
                result = request_bridge(token, {"type": "action", "keys": keys, "ticks": ticks})
                print(f"KI-Aktion: {keys or ['stop']} ({ticks} Ticks) | {result.get('ok')}")
            except Exception as exc:
                print("KI-Verbindung fehlgeschlagen:", exc)
                time.sleep(2)
            time.sleep(max(0.3, args.interval))
    except KeyboardInterrupt:
        try:
            request_bridge(token, {"type": "action", "keys": [], "ticks": 1})
        except Exception:
            pass
        print("\nAgent beendet.")


if __name__ == "__main__":
    main()
