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
   Chestplate. A turtle shell uses the speed iron ingot. Enchantments, trims and damage are kept.

You move 10% faster while wearing a swift **chestplate**, or any **two other** swift pieces. The
pieces can be different materials, and wearing more does not add more speed.

### Fireproof alloy

Surround a **netherite ingot** with 2 blaze rods (left and right) and 2 magma creams (above and
below) to make a Fireproof Netherite Ingot. Craft it with a copper, iron, gold, diamond or netherite armor
piece, or a turtle shell, to make it fireproof.

You have Fire Resistance while wearing a fireproof **chestplate**, or any **two other** fireproof
pieces. It lasts up to 2 seconds after you take them off.

### Leaping alloy

Put a **golden apple** between 2 emeralds (left and right) to make a Leaping Emerald.
Craft it with a copper, iron, gold, diamond or netherite armor piece, or a turtle shell.

You have Jump Boost while wearing a leaping **chestplate**, or any **two other** leaping pieces. It
lasts up to 2 seconds after you take them off.

### Creature of the Sea

Craft a **heart of the sea** with a trident, a sponge and a glow ink sac, in any order, to make a Sea
Stone. Craft it with a copper, iron, gold, diamond or netherite armor piece, or a turtle shell.

With it on your **chestplate**, or on any **two other** pieces, you:

- have Water Breathing
- sink four times faster, unless you hold jump
- walk underwater as fast as on land, and swim faster

Craft **any fish** with a gold nugget to make a **goldfish**. Eating one gives you 1 minute of Goldfish
Speed: 50% more speed for walking and swimming underwater, only while the sea armor is working.

### Liquid Aether

1. Surround a **totem of undying** with 2 diamonds (left and right), 2 **Instant Health** potions
   (above and below) and 2 nether wart (bottom corners) to make Liquid Aether.
   Normal, splash and lingering potions of either level all work, in any mix.
2. Craft Liquid Aether with a copper, iron, gold or netherite ingot, or a diamond, for the aether
   version of it.
3. Craft that with an armor piece of the same material. A turtle shell uses the aether iron
   ingot.

You have 2.5 extra hearts while wearing an aether **chestplate**, or any **two other** aether pieces.

### Mixing alloys

- Chainmail and leather armor cannot take alloys.
- Each armor piece holds one alloy; crafting on a different one replaces it. You can still have
  several properties at once, such as a swift chestplate with a fireproof helmet and boots.
- Every armor trim works on alloyed armor, added before or after the alloy.
- Alloyed armor keeps everything else it does. Gold still calms piglins, for example.

## Installing

Put the jar in your `mods` folder with [Fabric Loader](https://fabricmc.net/use/).
[Fabric API](https://modrinth.com/mod/fabric-api) is required. In multiplayer, the server and every
player need the mod.

## Building

Needs Java 25. `./gradlew build` puts the jar in `build/libs/` and runs the in-game tests.
