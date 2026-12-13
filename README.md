# AutoAction

A standalone Fabric client mod project for Minecraft Java 26.3. This repository is separate from MARCO.

## Build target

- Minecraft: 26.3
- Java: 25
- Fabric Loader: 0.20.1
- Fabric API: 0.166.2+26.3
- Fabric Loom: 1.19-SNAPSHOT
- Gradle: 9.8.0

## Current milestone (0.1.0)

- Dark navy and neon-green module menu.
- Menu key mapping on SDL3 Right Alt (AltGr on common German keyboard layouts).
- Categories: Navigation, Player, Movement, Inventory, HUD and Safety.
- Module state persistence in config/autoaction.properties.
- All-stop action and non-pausing screen.

**Important:** This is the UI/config foundation. The module entries are not all gameplay implementations yet. Pathfinding, hazard detection, movement automation, inventory interactions, and player proximity behavior need separate controllers and in-game tests. No compatibility or bug-free claim is made before a successful 26.3 build and runtime test.

## Build

Install JDK 25, then run gradle build. The output JAR will be in build/libs/.

## Safety

AutoAction should only be used in worlds and servers where the relevant automation is permitted. It does not attempt to bypass server-side protections.
