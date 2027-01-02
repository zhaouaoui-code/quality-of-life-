# Armors, Mushrooms, and Conveniences for Bedrock

The add-on for Minecraft Bedrock Edition (iPad, iPhone, Android, Windows, consoles and Realms). It has everything that the Java mod 1.12.0 has.
It needs Minecraft 26.70 or newer, and **no experiments**.

## Install it on an iPad or phone

1. Open the `.mcaddon` file, or hold it in the Files app and choose **Share**, then **Minecraft**. Minecraft starts and says that it imported the pack.
2. Make a new world, or edit one that you have (make a copy of it first).
3. Under **Behavior Packs** → **My Packs**, activate **Armors, Mushrooms, and Conveniences**. The resource pack is activated with it. If it isn't, activate it under **Resource Packs** too.
4. Play. Friends who join get the pack from the world by themselves.

**You have a world with an older version?** Make a copy of it, open the new file, and check in the settings of the world that both packs are active in version 1.12.0 before you open it. What to do if they aren't: [Your world from an older version](docs/oldworlds.md).

Mushroom huts, coffee trees, cafés, ferrite caves, Colories and corn mazes only appear on land that nobody has explored yet. With cheats on, `/mushroom_hut` brings you to the nearest hut, `/cafe` to the nearest café, `/ferritecave` to the nearest ferrite cave, `/colory` to the nearest Colory, and `/cornmaze` to the nearest corn maze.

## What is different to use

| | Java | Bedrock |
| --- | --- | --- |
| Put an alloy on armor | Craft both together | Wear the armor, hold the alloy and use it |
| Warped fungus against hoglins | In the other hand | In your main hand |
| Hammer: ground slam | Tap T | Sneak in the air, close to the ground |
| Hammer: leap | Tap T twice | Sneak and jump |
| Hammer: lightning bolt | Hold T | Hold use for 2 seconds and let go |
| Cross two Slash Katanas to block | Tap T | Hold one in each hand and use it |
| Cross two Dash Katanas and dash | Tap T | Hold one in each hand and use it |
| To the mushroom hut | `/teleport mushroom_hut` | `/mushroom_hut` |
| To the café | `/teleport cafe` | `/cafe` |
| To the ferrite cave | `/teleport ferrite_cave` | `/ferritecave` |
| To the Colory | `/teleport colory` | `/colory` |
| To the corn maze | `/teleport corn_maze` | `/cornmaze` |
| A barista in a bucket | With the mod Villagers and Buckets | Use an empty bucket on the barista |

## Everything in it

- [Alloys for armor](docs/armor.md)
- [Hoglins and cave spiders](docs/small.md)
- [Obsidian shuriken and the pouch](docs/obsidian.md)
- [Mushlings and spore balls](docs/mushrooms.md)
- [Mushroom huts, the Shroomlord and the Spore Chestplate](docs/shroomlord.md)
- [Saplingers and giant plants](docs/saplingers.md)
- [Ore gremlins and ore jocks](docs/gremlins.md)
- [Grazes and waves](docs/elementals.md)
- [Shulker bullets](docs/shulkers.md)
- [Dynamite, TNT, smoke and fuses](docs/dynamite.md)
- [Lightning](docs/lightning.md)
- [Thor's Hammer](docs/hammer.md)
- [Coffee trees and coffee wood](docs/coffeewood.md)
- [Coffee, and panning for gold and iron](docs/coffee.md)
- [Tame goats](docs/goats.md)
- [The French press](docs/coffeepress.md)
- [The café and the barista](docs/cafe.md)
- [Purest iron and the katanas](docs/katana.md)
- [Crossed katanas](docs/katanaguard.md)
- [The Dash Katana](docs/katanadash.md)
- [Purest iron boots](docs/boots.md)
- [Purest iron apples and silver hunger](docs/apples.md)
- [Ferrite caves and thermite](docs/ferrite.md)
- [Ferrite blocks for building](docs/ferriteset.md)
- [Colories](docs/colory.md)
- [Corn, popcorn and the corn maze](docs/corn.md)
- [Your world from an older version](docs/oldworlds.md)

Each page ends with a list of what is different from Java.

## Build it

`python3 bedrock/tools/build.py` writes the file into `bedrock/build/`. `bedrock/gen/` makes the items, blocks, mobs and pictures, and `bedrock/scripts/` is what runs in the game.
`python3 bedrock/tools/check.py <folder of Mojang's bedrock-samples>` looks for mistakes, and the tests in `bedrock/tests/` run on a real Bedrock server in the workflow `bedrock.yml`.
