# Agent Deck

**See what every Claude Code agent is doing, right from your phone.**

You launch a few prompts, some take an hour, and you lose track. Agent Deck puts all your sessions on one full-screen mosaic: one tile per agent, sorted by folder, with a live timer. A glance tells you who is working, who needs you, and what just finished.

![Agent Deck: folder overview and zoomed-in view](docs/screenshot.png)

## Features

- **Only what matters stands out.** Copper needs your answer, ivory is ready to open. Agents still working stay quiet in dark blue, a red tint means one stopped, and chats you have seen fade into the background.
- **A timer that means something.** It measures the current prompt, not the age of the chat, and pauses while Claude waits for you.
- **Your folders, nested.** Pinch or tap to go from all your projects down to a single repository, and the tiles grow to fill the screen.
- **One tap to the chat.** Open any session in the Claude app, or start a new one in the folder you are looking at.
- **Private by design.** Everything runs on your own computer. No account, no third-party server, no tracking.

## How it works

Claude Code [hooks](https://code.claude.com/docs/en/hooks) tell a small server on your computer when a session starts, waits or finishes. The Android app reads that server.

| Folder | Role |
|---|---|
| `android/` | The app: Kotlin and Jetpack Compose |
| `server/` | The local server: Kotlin and Ktor |
| `shared/` | Data models used by both |
| `hook/` | The Claude Code hook and its installer: Python, no dependencies |

## Get started

You need Linux, JDK 17, Python 3, the Android SDK and Claude Code.

**1. Start the server.** `AGENTDECK_ROOT` is the folder that contains your projects.

```bash
(cd server && ./gradlew installDist)
AGENTDECK_ROOT=/path/to/projects AGENTDECK_HOST=0.0.0.0 server/build/install/agentdeck-server/bin/agentdeck-server
```

**2. Install the hooks.** This edits `~/.claude/settings.json` after making a backup. Undo it with `--remove`.

```bash
python3 hook/install.py
```

**3. Install the app** on a phone connected over USB.

```bash
(cd android && ./gradlew installRelease)
```

**4. Connect.** Enter your computer's address, such as `192.168.1.20:8790`, and the access code stored in `data/token`.

To open a chat directly from its tile, turn on [Remote Control](https://code.claude.com/docs/en/remote-control) for your sessions.

## Settings

| Variable | Default | Purpose |
|---|---|---|
| `AGENTDECK_ROOT` | required | Folder that contains your projects |
| `AGENTDECK_HOST` | `127.0.0.1` | Set to `0.0.0.0` to accept your phone |
| `AGENTDECK_PORT` | `8790` | Server port |
| `AGENTDECK_DATA` | `data` | Sessions and access code |

If you change the port or the data folder, set `AGENTDECK_URL` or `AGENTDECK_DATA` for Claude Code too.

## Security

- The server is only reachable from your computer until you change `AGENTDECK_HOST`.
- Every request needs the access code, which the phone stores encrypted.
- Traffic is plain HTTP. Use it on a network you trust, or through a VPN such as Tailscale when away from home. Do not expose the port to the internet.
- The server keeps chat titles (or the first 60 characters of the prompt), folder paths and timings. It never stores conversations.

## Good to know

- Sessions appear after their next prompt once the hooks are installed.
- New chats open with the right GitHub repository for cloud sessions. To run on your computer, pick the folder in the Claude app.
- The app uses the [Geist](https://github.com/vercel/geist-font) typeface, under the [SIL Open Font License](docs/licenses/Geist-OFL.txt).
- Agent Deck is an independent project, not affiliated with Anthropic.
