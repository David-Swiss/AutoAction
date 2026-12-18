# AutoAction

**A modular Fabric client-side assistant for Minecraft 26.3.** AutoAction combines a configurable in-game control center with optional local automation and a local AI agent.

## Features

- Clean dark control center, opened with **Right Alt (AltGr)**.
- Toggleable modules grouped by category, with settings saved locally.
- Optional local Python agent and Ollama integration; no hosted AI API is required.
- Local A* navigation prototype and explainable Survival progression planning.
- Optional helpers for visible ore gathering, mature crop harvesting, fishing, food, durability and inventory safety.
- Read-only economy inspection; no automatic purchases.
- Optional, bounded defense against nearby hostile Minecraft mobs.
- Local SQLite memory for observations and task history.

## Compatibility

- Minecraft Java Edition **26.3**
- Fabric Loader **0.20.1 or newer**
- Fabric API **0.166.2+26.3 or newer**
- Java **25**
- Client-side only

## Installation

1. Install Minecraft Java 26.3 with Fabric Loader.
2. Install the matching Fabric API version.
3. Put the AutoAction JAR into the instance's `mods` folder.
4. Launch the Fabric profile.
5. Press **Right Alt (AltGr)** to open the control center.

The local AI agent is optional. Read the repository's `agent/README.md` before enabling it. Start with individual modules disabled and test features in a singleplayer world before using them elsewhere.

## Privacy

Game observations, settings and agent history are stored locally in the Minecraft instance. The optional model runs through local Ollama. AutoAction's agent bridge listens on loopback and uses a local token. The mod does not require a hosted AI API.

## Current status

This is an early **beta**. AutoAction is not yet a fully autonomous Survival player. Resource planning is available, but complete automatic crafting/smelting, comprehensive inventory management, long-distance Nether/End navigation and full game progression are not implemented. Some modules are prototypes and require in-game testing. Features marked **PLANNED** in the control center are not active.

## Source and issues

Source code and issue tracking: https://github.com/David-Swiss/AutoAction
