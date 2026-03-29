# Wiom OS Bot

Slack bot that serves as the single source of truth for Wiom's CSP Operating System. Powered by Claude API with retrieval-based architecture.

## What it does

- Answers any question about partner operations, communications, and edge cases
- Derives guidance from 17 context documents across 6 authority layers (L1-L6)
- Auto-flags feedback to `#os-feedback` when gaps or edge cases are detected
- On-demand document retrieval keeps per-question cost at ~$0.01-0.04

## Architecture

```
L1 — Root Context (Vision, Preamble, Doctrines)
L2 — System Reset (Leverage Points, Push-to-Pull)
L3 — Partner Understanding (JTBD, Model, Primitives)
L4 — Architecture (OS Intro, Clusters, OSTF Template)
L5 — Operating Systems (Customer Lifecycle, Exit OS)
L6 — Configuration (System Prompt, Feedback Workflow)
```

System prompt = L6.1 only (~30K chars) + compact document index.
Full documents loaded into memory, served via `lookup_document` tool on demand.

## Prerequisites

- Python 3.9+
- A Slack workspace with a bot app configured (see `slack_app_manifest.yaml`)
- Anthropic API key

## Quick Start

### 1. Clone and setup

```bash
git clone https://github.com/mukulyadav-dev/wiom-os-bot.git
cd wiom-os-bot
chmod +x setup.sh
./setup.sh
```

The setup script will:
- Create a virtual environment
- Install dependencies
- Prompt for your 3 credentials (first run only)
- Start the bot

### 2. Manual setup (alternative)

```bash
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt
```

Create a `.env` file:

```
SLACK_BOT_TOKEN=xoxb-your-bot-token
SLACK_APP_TOKEN=xapp-your-app-token
ANTHROPIC_API_KEY=sk-ant-your-key
CLAUDE_MODEL=claude-sonnet-4-6
FEEDBACK_CHANNEL=os-feedback
UPDATES_CHANNEL=os-updates
```

Start the bot:

```bash
python bot.py
```

### 3. Docker

```bash
docker build -t wiom-os-bot .
docker run --env-file .env wiom-os-bot
```

## Slack App Setup

1. Go to [api.slack.com/apps](https://api.slack.com/apps)
2. Create New App > From an app manifest
3. Paste the contents of `slack_app_manifest.yaml`
4. Install to workspace
5. Copy the **Bot User OAuth Token** (`xoxb-...`) and **App-Level Token** (`xapp-...` — generate one under Basic Information > App-Level Tokens with `connections:write` scope)

## Environment Variables

| Variable | Required | Description |
|----------|----------|-------------|
| `SLACK_BOT_TOKEN` | Yes | Bot User OAuth Token (`xoxb-...`) |
| `SLACK_APP_TOKEN` | Yes | App-Level Token (`xapp-...`) |
| `ANTHROPIC_API_KEY` | Yes | Anthropic API key (`sk-ant-...`) |
| `CLAUDE_MODEL` | No | Model ID (default: `claude-sonnet-4-6`) |
| `FEEDBACK_CHANNEL` | No | Channel for feedback posts (default: `os-feedback`) |
| `UPDATES_CHANNEL` | No | Channel for updates (default: `os-updates`) |

## Usage

- **DM the bot** with any question about partner operations
- **@mention** in any channel: `@Wiom OS Bot how should we handle a partner exit?`
- **Type `flag`** in DM to escalate the last answer to SD for review

## Project Structure

```
wiom-os-bot/
├── bot.py                  # Main bot — Slack events + Claude agentic loop
├── config.py               # Environment config loader
├── context_loader.py       # Loads docs, builds system prompt + index
├── feedback_handler.py     # Auto-posts structured feedback to Slack
├── context/                # 17 authority documents (L1-L6)
│   ├── L1.1 — ROOT — Vision to Strategy.txt
│   ├── L1.2 — ROOT — Preamble.txt
│   ├── L1.3 — ROOT — Doctrines.txt
│   ├── L2.1 — RESET — Systems Thinking Leverage Points.txt
│   ├── L2.2 — RESET — Push to Pull Context.txt
│   ├── L3.1 — PARTNER — Partner 101 JTBD.txt
│   ├── L3.2 — PARTNER — Wiom Model Context.txt
│   ├── L3.3 — PARTNER — Partner as System Component.txt
│   ├── L3.4 — PARTNER — Primitives Framework.txt
│   ├── L3.5 — PARTNER — Primitives Locked.txt
│   ├── L4.1 — ARCH — Introduction to OS.txt
│   ├── L4.2 — ARCH — Clusters.txt
│   ├── L4.3 — ARCH — OSTF Template v1.txt
│   ├── L5.05 — OS — Customer Lifecycle — CSL v1.txt
│   ├── L5.17 — OS — Exit OS v1.txt
│   ├── L6.1 — CONFIG — System Prompt v1.txt
│   └── L6.2 — CONFIG — Slack Feedback Workflow v1.txt
├── slack_app_manifest.yaml # Slack app config (copy-paste to create app)
├── setup.sh                # One-command setup + run
├── Dockerfile              # Container deployment
├── Procfile                # Heroku/Railway deployment
└── requirements.txt        # Python dependencies
```
