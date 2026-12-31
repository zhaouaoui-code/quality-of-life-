# Villagers and Buckets

A small Fabric mod for Minecraft 26.3. Carry a villager in a bucket, and get the very same villager back.

- **Right-click a villager with an empty bucket** to pick it up. You get a *Cleric Villager Bucket*, a
  *Librarian Villager Bucket* and so on, named after the profession.
- **Right-click a block with that bucket** to put the villager down there. You keep the empty bucket.

The villager that comes out is the one you put in: profession, level, trades, prices, health, age, name and how
you treated it stay as they were. Its bed and its workstation become free, and at the new place it looks for others.

There are no settings, no recipes and no new blocks.

## Good to know

- Hold the bucket in your main hand. With the bucket in your offhand, the trades open as usual.
- Every villager fits: all professions, also those of other mods, those without a job, nitwits and babies. Wandering traders and zombie
  villagers don't.
- If there is no room for the villager, or if it would burn, freeze, fall to its death or drop into the void, it stays in the bucket.
- Where you are not allowed to build, you can neither take villagers nor put them down.
- A full bucket is an item like any other. It can burn, and it is gone if it lies on the ground for five minutes.
- Before you remove the mod, put all villagers down. Without the mod, the game doesn't know the buckets and deletes them.
- A bucket that is copied in creative mode makes another villager with the same trades.

## Buckets from "Armors, Mushrooms, and Conveniences"

That mod had villager buckets up to version 1.7.1. Now they are in this mod, and you can install both. Full buckets that you still have
keep working:

- If you only have this mod, they become buckets of this mod by themselves, with the same villagers in them.
- If you have both, the same happens to each one as soon as somebody holds it. The big mod has to be version 1.7.2 or newer for that.
- With an older version, the big mod keeps picking villagers up itself, and this one stays out of its way.

## Installing

Put the jar in your `mods` folder with [Fabric Loader](https://fabricmc.net/use/).
[Fabric API](https://modrinth.com/mod/fabric-api) is required. In multiplayer, the server and every
player need the mod.

## Building

Needs Java 25. Run these in this folder:

- `./gradlew build` puts the jar in `build/libs/` and runs the tests on a server.
- `./gradlew runProductionClientGameTest` plays through the mod in a real client and saves pictures to
  `build/run/clientGameTest/screenshots/`. With `-PwithMod=<jar>` it does so together with another mod.

## License

[MIT](LICENSE)
