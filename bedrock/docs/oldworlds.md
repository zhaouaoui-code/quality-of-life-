# Your world from an older version

A world that you made with 1.11.1 goes on with 1.12.0: open it with the new file, and everything is still there. Your blocks, chests, armor and tools keep their names, enchantments, damage and charges, your mobs keep their names and leads, and a hammer that was in the air comes back.

## How to update

1. **Make a copy of your world first**: edit the world (the pencil beside it) and choose **Copy World**. Do the next steps with the copy, and with your world when the copy is fine.
2. Open the new `.mcaddon` file, as you did with the old one. Minecraft usually puts the new packs in the place of the old ones, because their version is higher. Don't delete the old ones yourself.
3. **Before you open the world**, edit it and look at what is **active** under **Behavior Packs**, and then the same under **Resource Packs**. The resource pack has **(looks)** behind its name. The text below the name of a new pack begins with "Version 1.12.0", and that of an old one says nothing about a version. For each of the two:

   | What is active | What to do |
   | --- | --- |
   | **Armors, Mushrooms, and Conveniences** in version 1.12.0 | Nothing, this one is right |
   | The same without "Version 1.12.0", which is 1.11.1 | Deactivate it, and activate 1.12.0 under **My Packs** right away: in the same settings, before you open the world |
   | Neither of them | Activate 1.12.0 under **My Packs** |

   If there is no 1.12.0 under **My Packs**, leave everything as it is, close the settings and open the file once more. Don't play until both are active in version 1.12.0.
4. Open the world and look into a chest with things of the add-on. If they are there, all is well. Friends who join get the new packs from the world.

Nothing is lost by changing the packs while the world is closed, and nothing by playing on with 1.11.1 for a while. But once you have played with 1.12.0, don't go back: 1.11.1 doesn't know the new items.

**Never open the world without the add-on**, not even for a moment. Minecraft throws away all items that it doesn't know then, in every chest that comes near you. Putting the add-on back doesn't bring them back, but your copy does.

If only one of the two packs is new, nothing is lost, but things look wrong or are missing until both are.

## On a Realm

We have no Realm, so this is not tested. Download the world of the Realm, do the steps above with the downloaded world, look whether everything is there, and then put it back in the place of the one on the Realm. Keep the old one until you have seen that it works.

## On a server

Put the new packs into `behavior_packs` and `resource_packs` in the place of the old ones. Then write the new version, `[1, 12, 0]`, into `world_behavior_packs.json` and `world_resource_packs.json` in the folder of the world **before you start the server**.
The server looks for exactly the version that stands there. If it still says `[1, 11, 1]`, you find `Configured pack ... was not found and was ignored` in the log, and the world opens without the add-on.

## What 1.12.0 repairs

Armor of a swift alloy could make you a little faster each time you joined with 1.11.1, until you ran or a potion ended. Now you have the right speed as soon as you join, and the normal one when you take the armor off.

## Old spores

Mushlings drop finished spore balls now. Spores that you still have stay where they are: put one alone into the crafting grid, and it becomes a ball.

## Where the new things are

- Land in which something has changed stays as it is. Mushroom huts, coffee trees, cafés, ferrite caves, Colories and corn mazes come on new land, so walk or fly to where you haven't been yet. With cheats on, the commands of each of them find places on new land.
- Minecraft only saves pieces of land in which something has changed. Where you only came by, it makes the land again the next time. So a coffee tree or a corn maze can stand in a place that you saw before, but never where you built something.
- A café stands there as a whole or not at all, also right beside old land.
- The first time that you are somewhere, your device works more for a few minutes, because the land farther away is made before you get there. Afterwards it is as it was with 1.11.1.
- Everything that isn't part of the land works at once: old goats can be tamed, old hammers, wires and gunpowder do what is new in 1.12.0, and the new recipes are there.

## Different from Java

- In Java the new file replaces the old one in the folder `mods`, and there is nothing to activate.
- Java saves all land that you have seen, so nothing new comes there. In Bedrock it can where nothing has changed.
