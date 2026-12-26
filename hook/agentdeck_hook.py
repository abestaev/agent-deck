#!/usr/bin/env python3
import json
import os
import sys
import time
import urllib.request
from pathlib import Path

AT = int(time.time() * 1000)
DATA = Path(os.environ.get("AGENTDECK_DATA") or Path(__file__).resolve().parent.parent / "data")
URL = os.environ.get("AGENTDECK_URL") or "http://127.0.0.1:8790"


def event_name(d):
    name = d.get("hook_event_name")
    if name == "PreToolUse":
        return "Waiting"
    if name == "Notification":
        return "WaitingPermission"
    return name


def claude_pid():
    pid = os.getppid()
    for _ in range(4):
        try:
            stat = Path(f"/proc/{pid}/stat").read_text()
        except OSError:
            return None
        name = stat[stat.index("(") + 1:stat.rindex(")")]
        if "claude" in name or name in ("node", "bun"):
            return pid
        pid = int(stat[stat.rindex(")") + 2:].split()[1])
    return None


def short_prompt(text):
    text = " ".join((text or "").split())
    if not text or text.startswith("<"):
        return None
    return text if len(text) <= 60 else text[:59].rstrip() + "…"


def main():
    d = json.load(sys.stdin)
    chat = os.environ.get("CLAUDE_CODE_BRIDGE_SESSION_ID") or os.environ.get("CLAUDE_CODE_REMOTE_SESSION_ID")
    busy = ("subagent", "workflow", "teammate")
    body = {
        "sessionId": d["session_id"],
        "event": event_name(d),
        "at": AT,
        "cwd": d["cwd"],
        "title": d.get("session_title"),
        "prompt": short_prompt(d.get("prompt")),
        "url": f"https://claude.ai/code/{chat}" if chat else None,
        "pid": claude_pid(),
        "isSubagent": bool(d.get("agent_id")),
        "backgroundWork": any(t.get("type") in busy for t in d.get("background_tasks") or []),
    }
    token = (DATA / "token").read_text().strip()
    req = urllib.request.Request(
        URL + "/api/events", json.dumps(body).encode(),
        {"Content-Type": "application/json", "Authorization": "Bearer " + token},
    )
    urllib.request.urlopen(req, timeout=1).close()


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        if os.environ.get("AGENTDECK_DEBUG"):
            print(repr(e), file=sys.stderr)
