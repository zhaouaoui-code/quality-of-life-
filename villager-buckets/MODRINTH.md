# Modrinth listing

| Field | Value |
| --- | --- |
| Name | Villagers and Buckets |
| Summary | Right-click a villager with a bucket to carry it, and right-click the ground to put it down. The same villager comes out, with its profession, level and trades. |
| Project type | Mod |
| Loader | Fabric |
| Game version | 26.3 |
| Client | Required |
| Server | Required |
| Categories | Mobs, Transportation, Utility |
| License | MIT |
| Icon | `src/main/resources/assets/villagers_and_buckets/icon.png` |
| Version | 1.0.0, release |
| File | `build/libs/villagers-and-buckets-1.0.0.jar` (not the `-sources` jar) |
| Changelog | The part for 1.0.0 in `CHANGELOG.md` |
| Dependencies | Fabric API (required) |

## Description

No more pushing villagers into boats. **Put them in a bucket!**

1. **Right-click a villager with an empty bucket in your main hand.** Now you hold a *Cleric Villager Bucket*, a *Librarian Villager
   Bucket*, a *Weaponsmith Villager Bucket* and so on, named after the profession.
2. Go wherever you want.
3. **Right-click the ground.** Out comes the villager, and you keep the bucket.

### The very same villager

It isn't a new villager that looks alike. It keeps its **profession, level, trades, prices, health, age and name**, and it
remembers how you treated it. Even a villager that nobody ever traded with keeps its profession.

Its bed and its workstation become free when you pick it up. At its new home it looks for others.

### Simple

Any empty bucket works. There are no recipes, no settings and no new blocks.

### Questions and answers

**Which villagers can I pick up?**
All of them: every profession, also those of other mods, villagers without a job, nitwits and babies. They can be asleep, or sit in a boat or
a minecart. Wandering traders and zombie villagers don't fit.

**What if there is no room?**
Then the villager stays in the bucket. It also stays there if it would burn, freeze, fall to its death or drop into the void.

**Can somebody steal villagers from protected land?**
Not where they aren't allowed to build. The mod respects spawn protection and adventure mode, and it asks mods that protect
land before it picks a villager up or puts one down.

**Why do the trades open instead?**
The bucket has to be in your main hand, not in your offhand. The trades also open where you aren't allowed to build.

**What if somebody is trading with the villager?**
The trade closes, and they get back the items they had put in.

**Can I lose a villager in a bucket?**
A full bucket is an item like any other. It can burn, and it is gone if it lies on the ground for five minutes, so take
good care of it.

**Can I still change the trades of a librarian by breaking its lectern?**
Not after it was in a bucket. The mod makes sure that a villager keeps its profession, so pick it up when you like its trades.

**Can I give it a name?**
Yes. Rename the bucket on an anvil, and the villager gets that name.

**I have villager buckets from "Armors, Mushrooms, and Conveniences". Do they still work?**
Yes. Install this mod, and your old buckets work with the same villagers in them. You can have both mods. Then each old bucket
turns into one of this mod as soon as you hold it. The big mod should be version 1.7.2 or newer, because older versions still
pick villagers up themselves.

**Do servers need it?**
Yes, the server and every player need the mod and Fabric API.

**What if I remove the mod?**
Put all villagers down first. Without the mod, the game doesn't know the buckets and deletes them.
