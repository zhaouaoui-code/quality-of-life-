# Your world from an older version

A world that you made with 1.11.1 goes on with 1.12.0: open it with the new file, and everything is still there. Your blocks, chests, armor and tools keep their names, enchantments, damage and charges, your mobs keep their names and leads, and a hammer that was in the air comes back.

## How to update

1. **Make a copy of your world first**: edit the world (the pencil beside it) and choose **Copy World**.
2. Open the new `.mcaddon` file, as you did with the old one. Minecraft puts the new packs in the place of the old ones, because their version is higher. Don't delete the old ones yourself.
3. **Before you play**, edit the world and look under **Behavior Packs** and **Resource Packs**. Both have to list **Armors, Mushrooms, and Conveniences** in version 1.12.0 as active. If one is missing, activate it again under **My Packs**.
4. Play. Friends who join get the new packs from the world.

**Never open the world without the add-on**, not even for a moment. Minecraft throws away all items that it doesn't know then, in every chest that comes near you. Putting the add-on back doesn't bring them back, but your copy does.

If only one of the two packs is new, nothing is lost, but things look wrong or are missing until both are.

## On a server

Put the new packs into `behavior_packs` and `resource_packs` in the place of the old ones. Then write the new version, `[1, 12, 0]`, into `world_behavior_packs.json` and `world_resource_packs.json` in the folder of the world **before you start the server**.
The server looks for exactly the version that stands there. If it still says `[1, 11, 1]`, you find `Configured pack ... was not found and was ignored` in the log, and the world opens without the add-on.

## Where the new things are

- Land in which something has changed stays as it is. Mushroom huts, coffee trees, cafés, ferrite caves, Colories and corn mazes come on new land, so walk or fly to where you haven't been yet. With cheats on, the commands of each of them find places on new land.
- Minecraft only saves pieces of land in which something has changed. Where you only came by, it makes the land again the next time. So a coffee tree or a corn maze can stand in a place that you saw before, but never where you built something.
- Everything that isn't part of the land works at once: old goats can be tamed, old hammers, wires and gunpowder do what is new in 1.12.0, and the new recipes are there.

## Different from Java

- In Java the new file replaces the old one in the folder `mods`, and there is nothing to activate.
- Java saves all land that you have seen, so nothing new comes there. In Bedrock it can where nothing has changed.
