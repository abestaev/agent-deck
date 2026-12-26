#!/usr/bin/env python3
import argparse
import json
import os
import shutil
import time
from pathlib import Path

SCRIPT = str(Path(__file__).resolve().parent / "agentdeck_hook.py")
EVENTS = {
    "SessionStart": None,
    "UserPromptSubmit": None,
    "PreToolUse": "AskUserQuestion|ExitPlanMode",
    "PostToolUse": None,
    "PostToolUseFailure": None,
    "Notification": "permission_prompt|elicitation_dialog|elicitation_url_dialog",
    "Stop": None,
    "StopFailure": None,
    "Interrupt": None,
    "SessionEnd": None,
}


def is_ours(handler):
    return any(str(a).endswith("agentdeck_hook.py") for a in handler.get("args") or [])


def main():
    ap = argparse.ArgumentParser(description="Ajoute ou retire les hooks agent-deck dans les réglages de Claude Code.")
    ap.add_argument("--remove", action="store_true", help="retirer les hooks")
    ap.add_argument("--settings", type=Path, default=Path.home() / ".claude/settings.json")
    opt = ap.parse_args()

    path = opt.settings.resolve()
    settings = json.loads(path.read_text()) if path.exists() else {}
    hooks = settings.get("hooks", {})
    for event in list(hooks):
        kept = []
        for group in hooks[event]:
            handlers = [h for h in group.get("hooks", []) if not is_ours(h)]
            if handlers or not group.get("hooks"):
                kept.append({**group, "hooks": handlers})
        if kept:
            hooks[event] = kept
        else:
            del hooks[event]
    if not opt.remove:
        for event, matcher in EVENTS.items():
            handler = {"type": "command", "command": "python3", "args": [SCRIPT], "timeout": 5}
            if event not in ("Interrupt", "SessionEnd"):
                handler["async"] = True
            group = {"hooks": [handler]}
            if matcher:
                group["matcher"] = matcher
            hooks.setdefault(event, []).append(group)
    if hooks:
        settings["hooks"] = hooks
    else:
        settings.pop("hooks", None)

    path.parent.mkdir(parents=True, exist_ok=True)
    if path.exists():
        shutil.copy2(path, f"{path}.agentdeck-{time.strftime('%Y%m%d-%H%M%S')}.bak")
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_text(json.dumps(settings, indent=2, ensure_ascii=False) + "\n")
    os.replace(tmp, path)
    print("Hooks retirés." if opt.remove else "Hooks installés. Ils valent pour les nouvelles sessions.")


if __name__ == "__main__":
    main()
