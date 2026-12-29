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

### Speed alloys

1. Craft a **breeze rod + bone + material** into a speed ingot or gem. The materials are copper
   ingot, iron ingot, gold ingot, diamond and netherite ingot.
2. Craft that with an armor piece of the same material to make it **swift**, such as a Swift Iron
   Chestplate. Chainmail uses the speed iron ingot. Enchantments, trims and damage are kept.

You move 10% faster while wearing a swift **chestplate**, or any **two other** swift pieces. The
pieces can be different materials, and wearing more does not add more speed.

## Installing

Put the jar in your `mods` folder with [Fabric Loader](https://fabricmc.net/use/).
[Fabric API](https://modrinth.com/mod/fabric-api) is required. In multiplayer, the server and every
player need the mod.

## Building

Needs Java 25. `./gradlew build` puts the jar in `build/libs/` and runs the in-game tests.
