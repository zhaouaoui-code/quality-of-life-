# Quality of Life

Small, vanilla-friendly improvements for Minecraft (Fabric).

## Features

### Warped fungus scares hoglins

Hold a **warped fungus in your offhand** and hoglins keep away from you, exactly
as they do from a warped fungus placed on the ground. Hoglins that are already
attacking calm down and back off.

- Works within 8 blocks sideways and 4 blocks up or down, the same as vanilla.
- The fungus is not used up.
- Zoglins are not affected, as in vanilla.

## Installing

Put the jar in your `mods` folder with [Fabric Loader](https://fabricmc.net/use/).
Fabric API is not needed. On a multiplayer server, only the server needs the mod.

## Building

Needs Java 25. `./gradlew build` puts the jar in `build/libs/` and runs the in-game tests.
