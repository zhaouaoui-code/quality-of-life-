# Armors, Mushrooms, and Conveniences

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

Surround a **golden apple** with 2 emeralds (left and right) and 2 obsidian (above and below) to make a
Leaping Emerald.
Craft it with a copper, iron, gold, diamond or netherite armor piece, or a turtle shell.

You jump 2.1 blocks high, just enough to land on something two blocks high, while wearing a leaping
**chestplate**, or any **two other** leaping pieces.

### Creature of the Sea

Craft a **heart of the sea** with a trident, a sponge, a glow ink sac and a wave rod, in any order, to
make a Sea Stone. Craft it with a copper, iron, gold, diamond or netherite armor piece, or a turtle shell.

With it on your **chestplate**, or on any **two other** pieces, you:

- have Water Breathing
- sink four times faster, unless you hold jump
- walk and sprint on the bottom as fast as on land, and swim faster. Jump off the bottom while sprinting
  to start swimming

Craft **any fish** with a gold nugget to make a **goldfish**. Eating one gives you 1 minute of Goldfish
Speed: 50% more speed for walking and swimming underwater, only while the sea armor is working.

### Liquid Aether

1. Surround a **totem of undying** with one of each rod: a breeze rod above, a blaze rod and a wave rod
   left and right, and a graze rod below. Put a potion of **Healing** or **Regeneration** in each corner.
   Normal, splash and lingering potions of every level and length all work, in any mix. That makes one Liquid Aether.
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

### Mushlings

Breaking a brown mushroom, red mushroom, warped fungus or crimson fungus has a 1 in 5 chance to turn
it into a **mushling** instead of dropping the item. Mushlings have the health and speed of a chicken
and run away from players.

- Nothing tempts them, and they can't be bred. Only breaking mushrooms gives you more of them.
- They drop 1 **spore ball** of their kind, and up to 1 more for each level of Looting.
- 1 in 10 also drops its **mushroom cap**, which you can wear on your head. It does nothing but look silly.
- 1 in 10 also drops a piece of **mushroom tissue**, which repairs a quarter of a Spore Chestplate in an anvil.

### Spore balls

Mushlings drop them, ready to throw.

| Ball | Where it lands |
| --- | --- |
| Warped | Thorny roots cover the ground, slow whoever walks through them and hurt them all the time, a heart per second |
| Crimson | A giant crimson fungus and small plants of the Nether grow on natural ground, with a few flames between them |
| Red | Random oak, birch, spruce or acacia trees, crops, flowers and berries grow on natural ground |
| Brown | Roots cover the ground and slow anything that walks through them |

- Thorny roots hurt you too, and pets and villagers. Bosses and near-bosses (ender dragon, wither, warden, elder guardian,
  ravager and breeze) are neither hurt nor slowed down by them. Other mods can add to the `quality_of_life:warp_immune` entity tag.
- Red and crimson balls grow plants on dirt, grass, sand, gravel, clay, stone, cobblestone, netherrack, end stone and
  other natural ground. Nothing grows on built floors such as planks and bricks, but the few flames of a crimson
  ball appear there too, and they spread to wood like any other fire. Data packs can change the
  list with the `quality_of_life:red_spores_grow_on` block tag.
- Where a crop grows, the ground turns into farmland. Under plants of the Nether it turns into nylium or soul sand if they can't grow otherwise.
- Both kinds of roots wither away after 20 to 30 seconds, counted from the last ball that landed there. Breaking one takes about 4½ seconds, whatever you hold. Water washes them away.
- Balls do not work on the surface of water or lava.
- Spores are gone, but those from older worlds still work: each one becomes a ball of its kind in the crafting grid.

### Mushroom hut and the Shroomlord

Every mushroom island that you haven't explored yet has one **mushroom hut**, a house in a giant red mushroom. Only some
small islands have none. Each of its chests holds 3 to 6 brown and 3 to 6 red spore balls, and some everyday loot. Nothing in it comes from the Nether.

- With cheats on, `/teleport mushroom_hut` (or `/tp mushroom_hut`) brings you to the door of the nearest one.
- In the middle stands a T of mushroom stems with a **Spore Heart** in it, a block that is found nowhere else. Put any mushroom cap on top
  of the heart, and the **Shroomlord** awakens.
- You can build the T somewhere else: a mushroom stem below the heart, and one on each of two opposite sides.

The Shroomlord has 180 health, between an iron golem and a wither, and can be beaten in iron armor. The damage below is on Normal difficulty and without armor.

- He shoots spores of all four kinds. They do 3 damage, and poison you, set you on fire, lock you in between mushroom stems that
  wither after a few seconds, or burst into a gust of wind that pushes you about 7 blocks back, even out of a boat. Knockback resistance, like that of netherite armor, helps against the wind.
- His fists do 6 to 8 damage, at most as much as the skull of a wither, and throw you up into the air, like those of an iron golem but not as high.
- He calls 3 or 4 small angry mushlings now and then. They drop nothing, and wither when he dies.
- If you hide from him, he digs his way to you.
- When a quarter of his health is left, he stands still, swells up, and after 2 seconds green spores burst out of him, but only once. They do 6 damage right beside him and less further away, down to 2, and make everyone within 8 blocks dizzy for about 10 seconds. A wall keeps them off.
- He always drops a **Spore Chestplate**, 2 to 4 spore balls of each kind, and a few mushrooms.

### Spore Chestplate

It is as durable as a netherite chestplate and protects a little better than an iron one (7 armor, 1 toughness).

- Below 2 hearts it gives you a random good effect for a few seconds, and below 1 heart another one: speed, regeneration, resistance,
  strength, absorption, or very rarely instant health. Each of the two helps once a minute at most.
- It can't be enchanted, but it takes every armor trim.
- **Mushroom tissue** repairs a quarter of it in an anvil, as often as you like: it never gets more expensive.
- It never disappears. When it is worn out it breaks, comes off by itself and lies in your inventory. Then it is just an item that nobody can wear, until you repair it.
- Only players and armor stands can wear it, no mobs.

### Saplingers

Rare walking saplings that live where their plant grows: oak, birch, spruce, jungle, dark oak, poplar and pale oak
forests, cherry groves, mangrove swamps (mangrove), savannas (acacia and coffee), jungles (coffee too), crimson and warped
forests, and the End. Each looks like its sapling, fungus or chorus flower in 3D.

- Feed tree saplingers a **carrot**, crimson and warped ones either **nether fungus**, and chorus ones a **chorus fruit**.
  It turns into a giant plant that grows up in front of you within a few seconds.
- Each kind has its own shape, drawn anew each time. The tallest are about 40 blocks high, the widest about 27 wide.
- It needs the ground the plant needs in vanilla. Spruce, jungle, dark oak and pale oak need a flat 2×2 patch.
- The **mangrove** stands on arched roots that you can walk and paddle a boat between. It needs mud, clay, grass or dirt, which may also
  lie under calm water up to 2 blocks deep: the roots then stand in the water and leave no hole in it. The **acacia** holds up 3 or 4
  flat umbrellas at different heights. The **coffee** tree is the smallest one, a bush about 16 blocks high and 19 wide with at most
  400 leaves full of berries.
- Plants replace only air, leaves, water, one layer of snow and the weak plants that saplings push aside in vanilla, and the mangrove
  also moss carpets and lily pads. If anything else is in the way, branches end there. If the trunk is blocked or too little of the
  plant would be left, a message tells you, the treat isn't used up and the saplinger stays.
- Growing blocks wait for anyone standing in their way, so nobody suffocates. Whoever is close to the trunk keeps a way out.
- They can be led on a lead. You get it back when they turn into a plant.

### Ore gremlins

Little gremlins of rock with their own ore growing on them. They walk around in caves, geodes and the Nether, harm nobody
and run away when they are hurt. Their eyes shine in the dark, and each gives off a light level of 5.

| Gremlin | Lives | Drops |
| --- | --- | --- |
| Coal | Caves, and lots of them on top of mountains | 2 coal |
| Copper | Caves, most of all trial chambers | 2 raw copper |
| Iron | Caves, most of all mineshafts | 1 to 2 raw iron |
| Gold | Caves, most of all in mesas, there also under the open sky | 1 to 2 raw gold |
| Redstone, lapis | Caves | 1 to 2 of their material |
| Diamond | Rare in caves, most of all ancient cities | 1 to 2 diamonds |
| Emerald | Rare in caves under mountains and on top of them | 1 to 2 emeralds |
| Amethyst | In and around geodes | 1 to 2 amethyst shards |
| Purest iron | Ferrite caves only | 3 to 6 purest iron nuggets |
| Nether gold | The Nether, a little more in fortresses | 1 to 9 gold nuggets |
| Nether quartz | The Nether | 1 to 2 quartz |
| Ancient debris | The Nether, very rare, most of all bastions | 1 to 2 ancient debris |

- They are easy to find in caves, in the Nether, on top of mountains and most of all in the places that they love. The more of an
  ore there is at a height, the more often its gremlin appears there. Only diamond, emerald, purest iron and
  ancient debris gremlins are hard to find. Diamond and ancient debris ones are even rarer than their ore.
- Some have a place that they love. There, this many of all gremlins are of that kind, plus the usual ones:

  | Place | Kind | How many |
  | --- | --- | --- |
  | Ancient cities | Diamond | 12 of 100 |
  | Trial chambers | Copper | 7 of 10 |
  | Mineshafts | Iron | 7 of 10 |
  | Caves under mesas | Gold | 6 of 10 |
  | Caves under mountains | Emerald | 5 of 100 |
  | Ferrite caves | Purest iron | 1 of 10 |
  | Nether fortresses | Nether gold | 1 of 4 |
  | Bastions | Ancient debris | 15 of 1000 |

- **Purest iron gremlins appear nowhere but in ferrite caves**, between all the others. Only the halls and tunnels of the cave itself count, not a normal cave beside or through it. A room that somebody
  digs into the rock doesn't count either, nor a floor that somebody lays on top of the ground, whatever they are made of. But a dark hut on the ground of the cave is still a part of it. In ferrite caves gremlins walk on ferrite, iron ferrite and cobblestone too, as far as these belong to the cave. With 12 health purest iron ones are as tough as diamond ones, and two hits with an iron sword are enough.
- On top of mountains, from a height of 100 up, coal gremlins and very few emerald ones (1 of 100) walk around, and on mesas only
  gold ones, by day and by night.
- Sculk sensors don't hear them unless one steps right onto a sensor, and the warden leaves them alone.
- **They stay away from places that you have lit up.** None appears within 16 blocks of a torch, lantern, campfire, candle, lamp or any other light that
  someone placed, not even behind a wall or in a dark corner. Natural light doesn't bother them: lava, glow lichen, glow berries, amethyst, fire, glowstone and shroomlights in the Nether, and sunlight
  that falls into a cave. But lava that you pour out, glow lichen and glow berries that you plant, and glowstone and shroomlights that you place, count as yours. The lights that belong to mineshafts, trial
  chambers, ancient cities and bastions don't keep them away either. Those that are already there can still walk into the light.
  Of lava, glow lichen, glow berries, glowstone and shroomlights in the Nether, and lights inside such structures, only those count that were placed with version 1.7.1 or later. Placing old ones again is enough.
- Up to 8 live in caves around you, plus 4 at a geode, 10 on top of mountains and 3 on mesas. Those you keep don't count. A new one
  may appear every 10 seconds, on natural ground or the floors of those structures. On top of mountains up to 3 come at a time, and on
  mesas it takes about a minute.
- Data packs can change the ground with the block tags `quality_of_life:cave_gremlins_spawn_on`, `structure_gremlins_spawn_on`, `ferrite_cave_gremlins_spawn_on`,
  `surface_gremlins_spawn_on`, `amethyst_gremlins_spawn_on` and `nether_gremlins_spawn_on`, the lights with `gremlins_avoid`, `gremlins_ignore`,
  `gremlins_ignore_in_structures` and `gremlins_ignore_in_the_nether`, and the places that they love with the
  structure tags `gremlins_love/ancient_cities`, `trial_chambers`, `mineshafts`, `ferrite_caves`, `fortresses` and `bastions` and the biome tags `gremlins_love/mesas` and `mountains`.
- Those that come out of deepslate are made of it, but purest iron ones are always made of ferrite. Those from the Nether don't burn.
- They are gone when you go far away, like most mobs in caves. Give one a name tag or put it on a lead to keep it.
- The light is an invisible block, like the light block of the game. Anything can be placed into it. It follows the gremlin and disappears with it.

#### Ore jocks

The big brother of all gremlins of its world, 2.3 blocks tall and with all of their ores except purest iron on it. There is one in the Overworld, made
of stone or deepslate, and one in the Nether, which fire doesn't hurt.

- **It fights.** It attacks players that it sees, smashes both fists down for 6 damage (3 hearts) on Normal difficulty and pushes them back. It has 120 health (60 hearts), a little more than the
  strongest leader of zombies, and a little armor. It can't be pushed around easily.
- **It is as rare as a diamond gremlin:** one of 100 that appear in caves or in the Nether, on natural ground where it has enough room. There is never more than one
  around you. Like them it stays away from lights that someone placed. None appear in peaceful worlds.
- **It always drops 5 times** one of its ores, picked at random, and 20 experience. In the Overworld that is raw copper, raw iron, raw gold, redstone, lapis lazuli, an emerald, a diamond or
  an amethyst shard, all equally likely, but never coal. In the Nether it is nether quartz, 2 to 6 gold nuggets, or ancient debris, which is rarer: about 4 of 10 drop at least one.

#### Colories

Small domes built into the walls of large caves in the Overworld: a colony, but for ore. Each has one ore jock and three ore gremlins of different kinds inside.

- **The ores are part of the wall.** It is one block thick, mostly smooth basalt with some andesite, diorite and cobblestone, or cobbled deepslate below 0, and 36 to 44 of its blocks are ores. **1 or 2 of them are always diamond**,
  and you can see one from the cave. The others are random: coal, copper, iron, redstone, lapis, gold, and at most 2 emeralds. There is no chest and no door. Mine your way in anywhere.
- **The jock minds its own business until you open the wall.** It walks around inside with quiet steps, doesn't notice you through the wall, and nothing hurts or pushes it there. As soon as there is a hole and it can
  see you, it roars, and a second later it comes. It fits through a hole that is 2 blocks wide and 3 high. In peaceful worlds only the gremlins are there.
- They wait for you, also when you go far away, and don't count as the gremlins and the jock that may be around you. Nothing ever comes back: no others appear inside, and an empty Colory stays empty.
- **They are pretty rare:** about one in every 600 × 600 blocks, and never two within 300 blocks. They are only in caves that are at least about 14 blocks wide and deep and 8 high, between heights of -50 and 50, in every biome but the deep dark. Ferrite caves
  count too, also higher up. They stay away from water, lava and all other structures. Only newly generated land has them.
- With cheats on, `/teleport colory` or `/tp colory` brings you to the floor of the cave right in front of the nearest one, and lets you see in the dark for 30 seconds. `/locate structure quality_of_life:colory` names
  one nearby, but like with other structures not always the nearest.
- Data packs can change their biomes with the tag `quality_of_life:has_structure/colory`.

### Grazes and waves

The two missing siblings of blazes and breezes.

A **graze** is a tree stump with a face, with moss and wood floating around it. It only spawns in the dark in and right beside
**woodland mansions**, and looks like the forest around its mansion: dark oak with green moss and a mushroom, or pale oak with pale moss and an
eyeblossom. It has 30 health. It crouches, jumps almost 4 blocks high at its enemy, or lower below a ceiling, and where it lands the ground jumps up in a
ring, up to 5.5 blocks away.

- Whoever stands on the ring takes 6 damage, like from the fangs of an evoker, and is thrown up. Jump over it to stay safe.
- The ring goes up and down one block at a time. Walls and chasms stop it. No block is changed.
- It drops 1 or 2 **graze rods**, more with Looting. One makes 4 **graze balls**, or it is the handle of a Dash Katana.
- A graze ball makes a small earthquake where it lands: up to 2.5 blocks away, 4 damage. A few blocks of the ground get cracks (grass
  turns into dirt, stone into cobblestone) and some flowers and grass on soil fall off. Crafted blocks, crops, saplings, torches and
  carpets stay, but a floor of plain stone gets cracks like natural ground.

A **wave** is an underwater blaze, with 20 health. It only spawns in and around **ocean monuments**, like guardians but less often, and goes after those
who are in the water, or who hit it first. It does not hum: you only hear it when it attacks or gets hurt. Out of the water it
dries out.

- It charges, and then shoots three wave balls one after the other.
- It drops a **wave rod**, more with Looting. One makes 4 **wave balls**, or it goes into a Sea Stone, or it is the handle of a Slash Katana.
- A wave ball bursts at the first enemy it hits, or on the ground. Whoever it hits takes 4 damage (2 hearts), and then the ball bursts
  into jets and drops of water that fly up to 8 blocks in every direction, in the air and under water: 4 damage for everyone else it reaches, **you too** if you are
  that close. Walls keep it out, it pushes nobody, and no water stays behind. The ball is just as fast under water as in the air, and does not sink there. It flies
  straight and follows nobody, and it glows, so you can see it coming in dark water.
- The balls that a wave shoots burst at the first one they hit as well, but only splash 2.5 blocks far, for 3 damage.

Neither ball hurts the pets or the team of whoever threw it, but animals and villagers do get wet, so mind where you throw a wave ball. Data packs can change where they live with the structure tags
`quality_of_life:grazes_live_in` and `waves_live_in`, where grazes are pale with the biome tag `pale_grazes_live_in`, and what graze
balls shake off with the block tags `graze_balls_shake_off` and `graze_ball_soil`.

### Shulker Cartridges and Bullets

- Every shulker drops 1 or 2 **Shulker Cartridges**, which look like the bullets that they shoot. They still drop their shells as before.
- A cartridge and a **wind charge**, in any order, make a **Shulker Bullet**. Right-click throws it, twice a second at most, and each works once.
- It does what a shulker's does: it follows its target, does 4 damage (2 hearts) and makes whoever it hurt float up for 10 seconds. Shields stop it.
- It follows whoever you aim at, up to 32 blocks away. If you just miss, it takes the monster closest to your crosshair. It only follows
  animals, villagers, players and others that did nothing to you when you aim right at them. Without a target it flies straight ahead.
- It hits whoever is in its way, bursts at walls and after 5 seconds, breaks no blocks, and one hit stops it in the air, like the ones of shulkers. You, your pets, what you ride and your team are safe.
- Unlike a shulker's it works in peaceful worlds too, and never turns one shulker into two.

### Cave spiders

Cave spiders no longer poison you. Their bite hurts a little more instead: 3 damage on Normal difficulty, where it was 2.

### Obsidian Chipper and Shuriken

- **Obsidian Chipper:** an iron ingot over a blaze rod. Hold right-click on obsidian to chip it away; each block gives
  9 to 12 chips and gets visibly smaller. It lasts 250 chips.
- **Obsidian Shuriken:** 3 chips in any order. It deals 7 damage (3½ hearts), half a heart more than an arrow's usual 6, and can
  be thrown every 1.5 seconds, a little slower than a bow shoots. It flies about half as far as an arrow from a fully drawn bow. It sticks where it lands, but 1 in 4 breaks on impact.
  The others stay there until someone picks them up. They are only gone once everybody is so far away, or has left the server, that the game unloads the place.
  - It breaks glass blocks and panes and flies on, a quarter slower each time. That gets it through about 4 blocks of glass in a row, and it still does its full damage behind them.
  - It cuts off vines, together with everything that hangs below, and they drop like with shears. This also works on weeping vines and cave vines, but it leaves the ones that you are climbing alone.
  - It does neither in adventure mode, or while the game rule `projectiles_can_break_blocks` is off. Data packs can change the blocks with the tags
    `quality_of_life:shuriken_breaks` and `quality_of_life:shuriken_cuts`.
  - Those that lie on the ground hurt whoever walks over them: one heart, at most once a second for each. That includes you, even if you jump and land on one, but if you sneak you can
    pick them up safely. Your pets, bosses, and anybody who stands still are safe, and nobody gets angry at you for it.
- **Shuriken Pouch:** an empty bundle with an iron ingot on each of its four sides. It holds 16 shuriken, filled and emptied like a bundle,
  and throws them on right-click. **Power, Punch and Flame** from an enchanting table or a book work on the shuriken thrown
  from it, by the same amounts as on a bow.

### Dynamite, mining TNT and fire TNT

- 1 TNT makes **4 sticks of dynamite**. Right-click throws one, up to twice a second, and it explodes where it lands. Dispensers can throw it too.
- The blast is small. It has a power of 1.25, while TNT has 4, but blocks resist it only half as much. One stick breaks about 4 or 5 blocks of stone,
  and more of softer blocks. Everything it breaks drops, and items that already lie around survive it.
- A direct hit takes up to 9 hearts without armor on Normal. That includes whoever threw it.
- **Mining TNT** is 1 TNT with 4 iron ingots around it, and 1 of it makes **4 sticks of Mining Dynamite**. They break about 3 times as much stone as normal TNT and dynamite,
  and leave all ores in the wall, so that you can mine them yourself, for example with Fortune. They hurt just as much as the normal ones, so step back.
  - Stone here is all stone that lies in the ground: stone, deepslate, tuff, granite, diorite, andesite, terracotta of the badlands, basalt, blackstone, end stone and so on, and also cobblestone.
    They break other blocks, like planks and stone bricks, as other explosives do. Netherrack, sandstone, calcite and dripstone are so soft
    that normal ones already break a lot of them, and these break hardly more.
  - Ores are all ores of the game and of other mods, ancient debris, gilded blackstone, blocks of raw metal, and the amethyst of geodes.
  - What they mine drops, and the next blast does not destroy it.
- **Fire TNT** is 1 TNT with 4 blaze powder around it, and **Soul Fire TNT** is 1 Fire TNT with 4 soul sand around it.
  They are lit like TNT and explode like it, and leave patches of fire up to 7 blocks around.
- 1 of them makes **4 sticks of Fire Dynamite** or **Soul Fire Dynamite**, which leave a few smaller patches.
- The fire is normal fire: it goes out on stone and dirt, but spreads to wood, leaves and other things that burn. It also burns items that lie in it.
  Soul fire hurts twice as much, does not spread, and goes out after 15 to 25 seconds, on any ground.
- On servers, players can't blow up or burn with thrown sticks what they are not allowed to break, such as the protected spawn. TNT and dispensers are not checked, like in the normal game.
- All of them follow the rules for TNT: in water they break and burn nothing, and if the game rule `tnt_explodes` is off, they can't be lit or thrown. Nobody can throw dynamite in adventure mode.

### Smoke and nausea

- 1 basalt makes 4 **Basalt Dust**, and 1 sulfur block makes 4 **Sulfur Powder**.
- **Smoke TNT** is 1 TNT with 4 basalt dust around it, and **Nausea TNT** is 1 TNT with 4 sulfur powder around it. 1 of them makes **4 sticks of Smoke Dynamite** or **Nausea Dynamite**.
  They explode like normal TNT and dynamite, and leave a cloud behind.
- A **Smoke Bomb** is 3 basalt dust, 1 gunpowder and 1 sand, and a **Nausea Bomb** is 3 sulfur powder, 1 gunpowder and 1 sand. Red sand works too.
  Bombs don't explode: they break nothing and hurt nobody. So they also work in adventure mode and if `tnt_explodes` is off. Dispensers throw them too.
- In smoke you see about 3 blocks far, and so do mobs. Those that are further away can't see you through it, and forget you after about 3 seconds, or about 15 if you have hit them.
  Until then they still walk to you, so don't stay where you are. Bosses always see you.
- Sulfur fumes give Nausea to everyone in them, also to whoever threw them. It ends about 4 seconds after leaving them. They do no damage. Mobs don't care, because in Minecraft nausea does nothing to mobs.
- A cloud of TNT reaches 6 blocks far and stays for 20 seconds, of a bomb 4.5 blocks and 15 seconds, and of one stick 3.5 blocks and 10 seconds. More of the same in one place join into one cloud that is a little bigger.
- Clouds fill open space, also around corners, through leaves and past doors, but not through walls. In water nothing comes out.

### Gunpowder fuse

- Right-click the ground with **gunpowder** to pour it out. It connects like redstone wire, also up and down one block, and to TNT. Break it to get the gunpowder back.
- Light it with flint and steel or a fire charge. Fire or lava beside it, burning arrows and mobs (not with `mob_griefing` off), and a dispenser with flint and steel light it too. Torches don't.
- The flame runs along it, 4 blocks in a second, with sparks and light. What has burned is gone.
- It lights all TNT that it touches, also mining, fire, smoke and nausea TNT, unless the game rule `tnt_explodes` is off. It sets nothing else on fire. Water washes it away.

### Lightning

Lightning that hits a lightning rod runs through copper wire, one block per tick, and charges what it reaches.

- **Copper Wire:** 3 copper nuggets in a row make 3. Lies on the ground like redstone, climbs blocks and goes up walls. It joins
  a rod, coil, battery, lever or metal floor beside it, and a resistor at its two electricity ends.
- **Tesla Coil:** a diamond with iron ingots left, right and above, and 3 copper blocks below. A strike or a battery charges it. Right-click with
  a netherite, iron, copper or gold sword, axe or spear to move the charge into the weapon.
- **Charged weapons** hold as many strikes as half of the durability they have left. Each hit uses one and stuns a mob or
  player for 1.5 seconds. The blue bar above the durability bar shows the strikes left. Bosses (`quality_of_life:warp_immune`) are not stunned.
  After that nobody can be stunned again for 3 seconds, and hits in that time use no strikes. Blocked hits don't stun.
  Stunned players can't move, jump, attack, dig or use items, and drop their guard.
  Enchanted weapons can't be charged. If you enchant a charged weapon, its lightning sleeps until the enchantments are gone.
- **Battery:** a hopper with 4 gold and 4 copper ingots around it. Each strike adds 7 Minecraft days of power, up to 14.
  Right-click turns it on and off. It powers the metal floor it is wired to and only runs down while it does.
  It also charges every empty tesla coil it touches or is wired to. That takes 7 days of its power, or what is left if it is at least half of that.
- Batteries and tesla coils lose their charge when they are broken, so they can't be carried around with it.
- **Electrified floor:** up to 6×6 blocks of any metal: iron, gold, netherite, raw metal, unoxidised copper (block, cut, chiseled, grate
  or bulb, waxed too), and blocks like steel or bronze from other mods. Twice a second it hurts everyone on it by 1.5, a little more than a berry bush,
  and now and then a hit also stuns them like a charged weapon, but only for half a second. It never slows anyone down.
  Gold does that 1.5 times and netherite twice as often as the other metals: on average every 1.3 seconds and every second instead of every 2 seconds.
  After a stun you can always move for at least a second, or half a second on gold and netherite.
  A strike without a battery lasts 30 seconds. The lists are the block tags `quality_of_life:electrifiable`,
  `quality_of_life:stuns_more_often` and `quality_of_life:stuns_twice_as_often`.
- **Lever:** between two wires, it lets lightning through only while it is on.
- **Resistor:** a copper wire, redstone and a gold nugget in any order. Electricity runs straight through it, and redstone comes in from
  the other two sides. It turns by itself to fit what is connected. Each new redstone signal opens or closes it.
- **Lightning Ball:** creative only. Lightning strikes where it lands, or the lightning rod within 2 blocks.

### Thor's Hammer

An iron block, a netherite ingot and an iron block in the top row, a wind charge, a breeze rod and a wind charge in the middle, and below them a trident
that is enchanted with **Loyalty**, at any level.

- **Hits as hard as a trident**, and does the same 8 damage when thrown. It lasts 1000 uses. In an anvil, each end rod repairs an eighth of that.
  Blocks of iron don't repair it any more. You can repair it as often as you like: it never gets more expensive.
  It never disappears. When it is worn out it cracks, and then it is just an item: you can't throw it, put it down or use its charge until you repair it, and it hits like a bare hand.
- **Right-click throws it**, head first and with a little wobble. After the first mob it flies on to others by itself, up to 3 altogether, and then back to your hand,
  through walls if it has to. When it is back it rests for a second before you can use it again. It only seeks monsters within 10 blocks that it can see, whoever attacks you, and more of the kind of mob that you threw
  it at. It leaves villagers, pets and mobs with a name or a lead alone, unless they attack you or you throw it right at them.
  Each throw makes you a little hungry, as much as sprinting for 10 blocks: four throws cost half a drumstick.
- **You can't lose it.** If you die it doesn't drop. Two seconds after you respawn, wherever that is, it comes flying from the direction where you died and lands in your inventory again,
  with its charge. Only in hardcore it drops like everything else. If you leave or change the dimension it is back in your inventory, and if there is no room it falls at your feet.
- **Sneak and right-click puts it down**, and right-click picks it up again. Neither explosions nor the ender dragon destroy it, and as an item it withstands fire and lightning.
- **Charge:** a strike of lightning gives it 6 charges, which is all it can hold. Each is good for one ground slam, one leap or one lightning bolt. It takes that where it stands, from a lightning rod right beside or
  above it, a copper wire, or a charged tesla coil that it touches or is wired to. In your hand, look at a charged tesla coil and press T, or right-click it, and the charge moves into the hammer.
  A battery only works through a tesla coil: battery → coil → hammer. An enchanted hammer can't be charged.
- **Tap T to slam the ground** with a charged hammer in your hand: you lift it over your head and smash it down, for 10 damage (5 hearts) to everyone within 5 blocks, and it throws
  everyone back. It does not go through walls and spares you, your pets, your mount and your team. It needs a pause of 1.5 seconds and ground within 3 blocks below you.
- **Tap T twice, quickly, to leap** 12 blocks up into the air: you point the hammer at the sky, and it pulls you up. The way down hurts like any other fall.
  But if you land on a mob, you take no damage. That mob and those within 2.5 blocks, 4 altogether, take the damage of the fall instead, up to 4 (2 hearts) each. Nobody gets pushed away. Your pets and your team are safe, but they don't soften your fall either.
  You keep running in the same direction, and it works in the air, too, for example out of a fall. There has to be room above your head, and you can't be stuck in a cobweb, a berry bush or
  powder snow, or else two taps are just a ground slam. After a second you can go on, for example slam the ground when you land.
- **Hold T to charge a lightning bolt**, for 2 seconds, and let go to shoot it, like a bow. A bar below the crosshair shows when it is ready. If you let go too early, nothing happens and the charge stays,
  but within less than half a second it is a tap, and slams the ground.
  The bolt goes straight to where you look, at once and as far as an arrow can fly (120 blocks), and hits the first one there for 100 damage that armor doesn't reduce.
  That kills even the strongest leader of a group of zombies. Bosses and those who almost are, such as ravagers, lose 25, but the ender dragon only when you hit its head:
  everywhere else it loses about 7, because it withstands every weapon there. The bolt also breaks end crystals.
  From there it jumps to up to 5 others within 4 blocks and takes 2 hearts from each. Those are chosen like when the hammer is thrown: monsters, whoever attacks you, and more of the kind that you shot at. Everyone else is safe. A bolt that hits nobody
  costs a charge too. It passes your pets and your team, but not walls or glass. Players can be hit where they can fight each other, and neither armor nor a shield saves them.
- T still opens the chat when you don't hold a charged hammer, unless you look at a tesla coil with an empty one or hold a katana in each hand. You can give the hammer another key in the controls.

### Villager buckets

Carrying villagers in buckets is a mod of its own since version 1.7.2: **Villagers and Buckets**, by the same author. If you still
have a full bucket from an older version, right-click the ground to put the villager down. This mod can still do that.

### Coffee

- **Coffee trees** grow in every savanna and jungle that you newly explore, one or two in about every second chunk. They are only 3 or 4 blocks tall, with red and yellow berries all over their leaves, and hardly two
  look the same.
  - Every block of **Coffee Leaves** that you break, or that decays after you felled the tree, drops 1 or 2 **Coffee Berries**, or more with Fortune, and now and then a stick. One block in five drops a
    **Coffee Sapling**, which makes about two per tree. Shears or Silk Touch give you the leaves themselves.
  - A sapling grows on grass and dirt, also with bone meal. It needs 3 blocks of height and 1 block of room on every side. Leaves and logs of other trees are not in its way,
    so saplings can stand right next to each other. With 2 free blocks between them, every tree gets all of its leaves and berries.
- **Coffee wood** is a light red-brown wood with everything that the other woods have: logs, wood, both stripped, planks, stairs, slabs, fences, fence gates, doors, trapdoors, pressure plates, buttons, shelves, signs,
  hanging signs, boats and boats with a chest. It works in every recipe that takes any wood. Planks and bark have four looks each, mixed at random, so a wall doesn't repeat itself.
  Wandering traders sell saplings and logs now and then.
- **Pan:** 8 sticks around 1 string. Place it anywhere and right-click it with berries. Hold the button to put in up to 9.
- The berries dry in the sun and turn into coffee beans: **light roast** after 3 days, **mid roast** after 6 and **dark roast** after 9. Each bean dries on its own, so you can add
  more at any time, and you can put light and mid roast beans back in.
  - A pan needs open sky above it; glass is fine. It does not dry in rain or snow, at night, or in the Nether and the End.
  - Nights that you sleep through cost no sun, and a pan goes on drying while you are far away. Nothing burns or spoils.
  - Right-click takes out the strongest beans. If there are none yet, it tells you how long they need. Sneak and right-click with an empty hand to take out everything, berries too.
    A berry that you take out starts again from the beginning.
- **French Press:** a glass bottle, a pan and another glass bottle, one below the other. Place it anywhere and right-click it with 2 roasted beans and a water bottle, in any order.
  - It brews by itself for 10 seconds: first the water turns brown, then the plunger goes down. Take the coffee out with a glass bottle, and the press is ready for the next one.
  - If the beans are different, the weaker one decides. Click it with anything else to read what is missing. Sneak and right-click with an empty hand to take the beans out before it brews.
  - Whoever breaks it gets the beans back, even while it brews.
- **Coffee:** you can drink it at any time, and get the bottle back.
- Coffee gives you **Coffee Rush**: sprinting, jumping while you sprint and swimming fast cost no hunger, and you can sprint even when you are too hungry for it.
  Everything else costs as much as always. It lasts 3 minutes for a light roast, 6 for a mid roast and 9 for a dark roast.
- **Panning for gold and iron:** hold right-click with the pan while you look at the water of a river. You scoop sand out of it and swirl the pan until the sand is gone, which takes 2.5 seconds, and sometimes something is left in the pan.
  Keep holding and the next scoop follows. It works from the shore, standing in the water and swimming, but not with your head below it. The pan doesn't wear out, and the river stays as it is.

  | Rivers near | What you find | How often |
  |---|---|---|
  | Deserts, up to 32 blocks away | 1 gold nugget | 1 of 8 scoops |
  | Mesas, up to 32 blocks away | 1 or 2 gold nuggets | 1 of 4 scoops |
  | Cherry groves, up to 64 blocks away | 1 or 2 iron nuggets | 1 of 4 scoops |
  | Cherry groves as well, on its own | 1 ferrite dust | 1 of 3 scoops |
  | Pale gardens, up to 64 blocks away | 1 iron nugget | 1 of 8 scoops |
  | Pale gardens as well, on its own | 1 ferrite dust | 1 of 6 scoops |
  | All of these rivers | a whole ingot instead of nuggets, gold or iron | 1 of 300 scoops |

  - The nearest land decides what a river has. Other rivers have nothing, and the game says so.
  - In deserts and mesas a river has gold along its whole width, also where its water belongs to the desert or mesa already, up to 48 blocks away from the river itself. Wells, pools, water from a bucket, lakes that no river flows into and the sea are no rivers, so there you put the pan down as on any block.
  - **A river runs out:** every part of it, 16 by 16 blocks, has 40 scoops. Then it is empty, for everyone, and you have to go along the river or come back later.
  - **And it fills up again:** the river brings one scoop every 30 seconds as long as nobody pans there, also while you sleep or are far away. Every scoop that someone takes starts these 30 seconds again. An empty part works again after 5 minutes, and has everything again after a day of 20 minutes.
  - With a pan in your hand you see gold or iron sparkle on the water now and then, where there is still some.
  - What you find stays in the pan, and you see it lie there, also in your hand. Up to 64 of each kind fit in. What is too much falls on the ground.
  - To take it out, put the pan down and right-click it. You get all of it at once. Sneak and right-click to put the pan down in a river.
  - If you break a pan, you get the empty pan and everything that was in it. A pan with metal in it can't be made into a French press.
- **Barista:** put a French press near a villager without a job, on the ground or on a counter, and the villager becomes a barista. Baristas buy berries and beans and sell coffee.
  They do everything that other villagers do: they learn more when you trade, work at their press in the morning and have new goods then, and turn into zombies that you can cure.

  | Level | Buys for 1 emerald | Sells |
  |---|---|---|
  | Novice | 12 Coffee Berries | Light Roast Coffee for 2 emeralds |
  | Apprentice | 6 Light Roast Coffee Beans | Mid Roast Coffee for 4 |
  | Journeyman | 4 Mid Roast Coffee Beans | Dark Roast Coffee for 6, a Coffee Sapling for 3 |
  | Expert | 3 Dark Roast Coffee Beans | a Pan for 4, a French Press for 8 |
  | Master | | 4 Dark Roast Coffee Beans for 7 |

  - With **Villagers and Buckets**, the other mod by the same author, you can carry a barista in a bucket like every villager. Job, level and trades stay as they are.
  - A barista that you cured gives you better prices for everything except dark roast beans. Otherwise you could get rich by buying them and selling them back.
  - Baristas throw Coffee Berries or Light Roast Coffee Beans to the heroes of a village, as other villagers do with their own things.
  - Baristas alone are no village. Other villagers with beds, a bell or workstations have to live around them before raids and zombie sieges can happen there.
- **Cafés** stand in savannas that you newly explore, about one every 300 blocks, but never right next to a village or a pillager outpost. Each is a small shop out of coffee wood with a striped
  awning, a smoking chimney, and a barista behind the window.
  - Stand on the terrace to trade through the window. The barista stays behind the counter for good, and zombies can't get in there.
  - Go in through the door and the little gate for the 2 chests. Each has coffee berries and beans of all 3 roasts, and some everyday things such as bread, paper and emeralds.
  - The French press in the window works, and there are berries in the 2 pans at the side. They start to dry when you come there for the first time.
  - With cheats on, `/teleport cafe` or `/tp cafe` brings you to the door of the nearest café. `/locate structure quality_of_life:cafe` shows a place up to 45 blocks beside it; look for the smoke.
- **Tame goats:** feed a goat coffee berries. Each one tames it with a chance of 1 in 3, and you see hearts when it worked. Kids can be tamed too, and the kids of two of your goats are yours from the start.
  - It follows you like a wolf and turns up next to you when it falls too far behind. While you are in another dimension, it stays behind and waits for you. Right-click it with an empty hand to let it stay where it is, and again to take it along.
  - It rams your enemies: whoever attacks you or your goat, whomever you attack, and monsters within 10 blocks that it can see and reach, creepers too. It lowers its head, runs up and
    throws them far away for 6 damage, or 3 if it is a kid. Then it comes back to you and rests for 4 seconds. What it kills drops experience, as with wolves. A goat that stays doesn't fight, and one on a lead
    only rams what comes within 6 blocks of whoever holds it. In deep water it is slow, and only rams what comes near.
  - You, villagers, iron golems and your other pets are always safe from it, and so are other players, unless you hit them first where players can fight each other. It leaves mobs that are only
    dangerous when somebody provokes them alone, monsters with a name or a lead or in a boat or minecart, and the pets and horses of other players, unless they attack you or the goat.
  - It doesn't ram zombie villagers that are weak or being cured. Before that they are enemies like all others, so tell your goat to stay when you want to cure one.
  - It has 30 health instead of 10, and each berry heals 4. Wheat, buckets, leads and name tags work as before. So do boats and minecarts, but your goat doesn't get into one while it has an enemy, or when a monster sits in it. It no longer leaps about or rams others at random. If it dies, you read about it in the chat. Wild goats are the same as always.

### Corn and popcorn

- **Corn mazes** stand beside villages in plains and taigas that you newly explore. About two of three of these villages have one, close to the houses and with its entrance towards them.
  - Each maze is 25 by 25 blocks with walls 3 blocks high, and no two are the same. Hay bales with jack o'lanterns on them mark the entrance. In the middle a scarecrow stands beside a barrel with corn, popcorn, butter, seeds and now and then emeralds.
  - Some corn stalks have ears, about 40 in a maze. Break them to get 1 corn each. The ears don't grow back, but you can plant kernels.
  - Villagers, iron golems and stray cats that get into a maze walk out of it again. Whoever gets stuck on the way, like a golem beside the arms of the scarecrow, is a few steps further on as soon as no player is within 12 blocks. Villagers who have their bed or work in there stay, also if a free bed or workstation is at most 5 blocks away from them, and so do your own cats and golems. Villagers also stay for the meeting at a bell in there. Where you have cut the corn, all of them walk as they like.
  - With cheats on, `/teleport corn_maze` or `/tp corn_maze` brings you to the entrance of the nearest one. `/locate structure quality_of_life:corn_maze` works too.
- **Corn:** food, or put it into the crafting grid to get 12 **Corn Kernels**. Plant those on farmland. They grow like wheat, in 6 steps, and need a free block above them, because corn gets two blocks high. A ripe plant gives 1 corn and now and then a second one,
  or more with Fortune. If you break it too early, you only get the kernel back.
- **Corn Stalks** are the hedges of the maze. Nobody can walk through them, and they break at once. With shears or Silk Touch you get them for your own maze. They stand on soil and on each other, up to 3 high, and burn as well as leaves.
- **Butter:** put a milk bucket into the crafting grid. You get 4 butter and the empty bucket.
- **Popcorn:** every bag is made in a bundle, and you get the bundle back when you have eaten it.

  | To get | You need |
  |---|---|
  | Unpopped Popcorn Bag | 8 corn kernels around an empty bundle of any color |
  | Popcorn Bag | the unpopped one out of a furnace, smoker or campfire |
  | Unpopped Buttered Popcorn Bag | an unpopped popcorn bag and 1 butter |
  | Buttered Popcorn Bag | the unpopped buttered one out of a furnace, smoker or campfire, or a popcorn bag and 1 butter |

  - A bundle with something in it doesn't work, so you can't lose what is in there. A dyed bundle comes back without its color.

  | Food | Hunger |
  |---|---|
  | Corn | 2 |
  | Butter | 1 |
  | Popcorn Bag | 4 |
  | Baked potato, to compare | 5 |
  | Buttered Popcorn Bag | 6 |

### Ferrite caves

Below about every second **cherry grove** and every fifth **pale garden** that you haven't explored yet lies a cave of **ferrite**, a dark grey rock. No two are alike: some are a room or two with a tunnel, others are a network
of halls and tunnels about 100 blocks across, with ledges, pillars, pools and glow berries. Almost all of them lead into the normal caves around them, mostly in several places, and mobs and ore gremlins live there as in every dark cave. **Purest iron gremlins** live only there: see "Ore gremlins".
What the game puts into other caves can be in these too, such as a mineshaft, a room with a spawner, a geode or dripstone. Most of them have nothing like that.

- From above most of them are hidden:
  - About 1 of 4 has an opening: a hole in the grass or in a slope, with moss and petals where the light falls in, or pale moss below a pale garden.
  - About half of the others have a **small spike of thermite** in the grass, 2 or 3 blocks high. One of the rooms is right below it, and a thin vein of thermite and ferrite leads down there.
  - The others show nothing. You find them from other caves.
- With cheats on, `/teleport ferrite_cave` or `/tp ferrite_cave` brings you to the nearest one, beside its opening or spike. If there is none, you stand right above its biggest room, and the chat says how many blocks below you it is.
  `/locate structure quality_of_life:ferrite_cave` works too.

| Block | Mine it with | What it does |
| --- | --- | --- |
| Ferrite | Any pickaxe | A stone to build with, as hard as tuff |
| Iron Ferrite | A stone pickaxe or better | Smelt 1 in a furnace or blast furnace to get 1 **purest iron ingot** |
| Thermite | Any pickaxe | Gunpowder turns it into lava |

- There is more iron ferrite the bigger the cave is: about 6 in a small one, and 15 to 25 in a big one, most of it where you can see it. Fortune doesn't give more. Mining TNT and mining dynamite leave it in the wall for you.
- **Other ores lie in patches of cobblestone** in the walls, floors and ceilings, about 4 in a small cave and 10 to 30 in a big one: coal, copper, iron, gold, redstone, lapis, diamond, and emerald below cherry groves.
  They are about as frequent as in normal caves at the same height, so mostly you find coal and copper. Below height 0 it is cobbled deepslate. Mining TNT and mining dynamite break the cobblestone and leave these ores too.
- **Thermite burns when gunpowder burns beside it, on it or below it.** Pour some there and light it, and see "Gunpowder fuse" for how. The thermite turns white-hot, sprays sparks, and 2 seconds later it is a **full source of lava**.
  - **Burning thermite and lava light all thermite that they touch.** So the fire runs through a whole vein, block after block, no matter how long it is. Lava does it at once, also from a bucket or a dispenser, and also while it flows.
  - Nothing else lights it: not fire, flint and steel, fire charges, lightning or explosions.
  - Nobody can put it out, mine it or push it while it burns. Whoever touches it or stands on it loses a heart twice a second and burns for 3 seconds.
  - It burns under water too. The water turns the lava into obsidian, as always.
  - Thermite in caves never lies where lava could reach it, so nothing burns before you do something.

### Ferrite blocks

Ferrite is a stone to build with. Out of this one rock you get 21 blocks for walls, roofs and floors. They are as hard as ferrite, and any pickaxe mines them. In creative mode they are in the tab for building blocks, right behind ferrite.

| Block | Looks like | Crafting |
| --- | --- | --- |
| Polished Ferrite | Smooth, with a light edge | 4 ferrite in a square make 4 |
| Ferrite Bricks | Bricks that lie and stand by turns | 4 polished ferrite in a square make 4 |
| Cracked Ferrite Bricks | The same with cracks | Smelt ferrite bricks |
| Ferrite Tiles | Round roof tiles | 4 ferrite bricks in a square make 4 |
| Chiseled Ferrite | Two crossed katanas | 2 ferrite brick slabs on top of each other make 1 |
| Ferrite Pillar | Stands or lies, like a quartz pillar | 2 polished ferrite on top of each other make 2 |
| Ironbound Ferrite | Corners of purest iron | 5 polished ferrite in a cross and 4 purest iron nuggets in the corners make 5 |

- **Stairs, slabs and walls** are there of ferrite, polished ferrite, ferrite bricks and ferrite tiles. You craft them like all others. They work under water, and the walls join all other walls.
- **Roofs:** the tiles of ferrite tile stairs hang down to the lower side, whichever way the roof looks. On corners lies a tile of its own, and two roofs meet in a valley.
- A **button** (1 polished ferrite) and a **pressure plate** (2 polished ferrite) work like those of polished blackstone. Players and mobs press the plate, items don't. Both break easily, even by hand.
- The **stonecutter** makes all of these blocks but the button, the pressure plate, ironbound ferrite and cracked ferrite bricks: of 1 ferrite, for example, 1 ferrite tile stairs or 2 ferrite tile slabs.
- What you build with these blocks is no cave for ore gremlins, and mining TNT breaks it like stone bricks.

### Slash Katana and Dash Katana

Two swords out of purest iron, and the only ones that are worth holding in both hands. They cut in the same way, and differ in what two of them do when you press T.

- **Purest iron:** smelt **ferrite dust**, which you pan for in rivers near cherry groves and pale gardens, in a furnace or a blast furnace. Each makes a purest iron nugget, and 9 nuggets are an ingot. Or smelt iron ferrite from ferrite caves: 1 makes a whole ingot. Purest iron gremlins, which live in these caves, drop 3 to 6 nuggets. Purest iron is not iron: recipes that need iron don't take it, and the other way round.
- **Slash Katana:** 2 purest iron ingots above a **wave rod**, which waves drop. **Dash Katana:** 2 purest iron ingots above a **graze rod**, which grazes drop. One katana is like an iron sword: as much damage, as fast, the same enchantments, and it lasts as long. Purest iron ingots repair it in an anvil.
- **A katana in each hand, no matter which:** your clicks follow a pattern: **a swing, two cuts, three cuts**, and then over again.
  - The **swing** is one big level swing of your main hand. It hits like a sword, and sweeps like one: everybody beside the target gets pushed back a little and 1 damage, more with Sweeping Edge. Unlike a sword it also does that while you run or jump.
  - **Two cuts:** your main hand cuts steeply down, and 3 ticks later your other hand does, for 2 enemies at most.
  - **Three cuts:** the same two, and after 3 more ticks your main hand cuts once more, straight down, for 3 enemies at most.
  - Each cut hits one enemy, with the full damage of the katana that makes it. The first one goes to whoever you point at, and each further one to somebody new: the nearest one within your reach, in front of you and not behind a wall. If there is nobody new, it hits the same one again. Nobody else notices a cut.
  - Neither the swing beside its target nor the further cuts hit villagers, baristas, wandering traders, golems, armor stands, whoever belongs to somebody, is on a lead or on your team, players whom you can't hurt, or what you ride. If you point at one of them, a click hits them only once, as with a sword, unless they are after you. Everybody else can be next, and a cow too.
  - Only a click at full strength that hurts somebody counts. The next one goes on with the pattern if it comes within 1.5 seconds. Otherwise, or if you put a katana away, it starts over with the swing. If you click before the indicator is full, you get a single weak hit, and the pattern waits for you. So it does if you click into the air.
  - You are also faster: 2 clicks in a second at full strength instead of 1.6. 10 clicks are 19 hits, and do 114 damage to a single target without armor instead of 60.
  - Each katana uses its own enchantments, on the one it cuts. So one can have Sharpness and the other one Smite or Looting. Only the first cut of a click can be a critical hit. Who was hit already can be up to 1.5 blocks out of your reach for the next cut.
  - They push softly, also if you click too early: about a third as far as a sword, never out of your reach, and only the first cut of a click that hits somebody does. So enemies stay where you can hit them again. The Knockback enchantment pushes as hard as always.
  - Each katana wears out by one with the swing and with each of its cuts. Change what you hold before the last cut, and the others don't come.
- **T needs two of the same katana.** With a **Slash Katana in each hand** you block, and with a **Dash Katana in each hand** you dash. With one of each T does nothing but tell you that you need two of the same. The block and the dash recharge on their own.
- **Block:** with a Slash Katana in each hand, one tap on T crosses them in front of you for 2.5 seconds. They block what a shield blocks, from the front: hits of mobs and players, arrows, tridents, fireballs, shulker bullets and explosions, and what this mod throws as far as a shield helps against it. Arrows bounce off, and who hits you from close by is pushed back a little.
  - **When the 2.5 seconds are over, letting the blades down throws enemies back.** Monsters and whoever else is after you, no further than 4 blocks away in front of you and not behind a wall, fly about 4 blocks back, and so do other players whom you can hurt. It only pushes them: no damage, and nobody gets angry. Who is hard to push moves less, and bosses hardly move. Animals, villagers, pets, golems that aren't angry, and whoever is on a lead or on your team stay where they are. It also comes if nothing hit you, but not if the block ends early.
  - It starts at once, and you can walk and jump meanwhile, but not sprint, attack or use anything. It also works while you ride or row a boat. Your next click is the first one of the pattern.
  - Each blocked hit wears each katana out by 2 and costs you 1 food point, which is half a drumstick, but never more than 6 in one block. A hit of 10 damage or more counts as three. Without any food you can't do it. If nothing hits you, it costs nothing. In creative mode it is free, and in peaceful it costs no food.
  - Afterwards you rest for 15 seconds, and all Slash Katanas show it. Other katanas, dying or leaving the game don't make it shorter. You can attack meanwhile. A soft sound tells you when you can do it again.
  - It ends early if you put a katana away or take a Dash Katana instead, if one of them breaks, or if somebody hits it with an axe. It doesn't stop what goes through shields, like magic, the boom of a warden and arrows with Piercing, and nothing from behind.
- **Dash:** with a Dash Katana in each hand, one tap on T crosses them in front of you, and you rush 7 blocks straight ahead, right through everybody in your way. At the end you tear the blades apart. It takes less than half a second.
  - **Nothing hurts you on the way**, from the moment when the blades cross until a moment after the end: no hits, arrows, explosions, fire or falls. Arrows fly right through you, and nobody can push you. Lava that you end up in burns you as always.
  - **Every enemy on the way is cut**, up to half a block beside you and 5 at most, the first ones first. That is 6 damage, as much as a cut, and armor helps against it. Then they **bleed for 2 seconds**: 1 damage every half a second, 4 in all, and no armor helps. Another dash makes them bleed for 2 seconds again. Milk stops it. Bosses lose the 6, but don't bleed.
  - **All enchantments of swords count**, as if you had hit them with the Dash Katana in your main hand: Sharpness, Smite and Bane of Arthropods add to the 6 damage, Fire Aspect sets enemies on fire, and Knockback pushes them aside, out of your way. Looting works on either of the two katanas, and the better one counts, also for enemies who bleed to death while you hold both. Only Sweeping Edge has nothing to do here. Strength and Weakness count as they do for a hit. Bleeding is always the same.
  - Enemies are monsters, whoever else is after you, and other players whom you can hurt. You pass animals, villagers, pets, golems that aren't angry, and whoever is on a lead or on your team without doing anything to them. So you do with endermen, piglins and zombified piglins, unless they are after you.
  - You go level and straight to where you looked. Blocks stop you, and you never get through walls, closed doors, fences, panes or gaps that are too low, and not over a fence by jumping first. You climb stairs, slabs and steps of one block, and follow them down. You break and open nothing. Cobwebs and thorny roots hold you, and in water or lava you only get half as far.
  - **It makes jumps longer.** In the air you go 7 blocks level, and then fall on as fast as in any jump. So a jump out of a sprint gets you about 11 blocks far instead of 4. You can only do it once until you have been on the ground, in water or on a ladder. What you fell before still counts when you come down after the dash.
  - It costs 1 food point, and 2 durability of each katana, and 1 more of each for every enemy that it hits. Without any food you can't do it. In creative mode it is free, and in peaceful it costs no food.
  - Afterwards you rest for 10 seconds, and all Dash Katanas show it. You can attack at once, and a soft sound tells you when you can dash again.
  - You can't dash while you ride, glide, fly, sleep, dive or are stunned.
- While you hold two katanas, also one of each, T doesn't open the chat. The / key still does, or put one of them away. It is the same key as for Thor's Hammer, and you can change it in the controls.
- A katana in your other hand alone does nothing.

### Purest Iron Boots

Boots out of 4 purest iron ingots, in the shape of all boots, that let you jump again on water, twice.

- **Jump off the water:** press jump in the air above water, or while you float at the surface, and you jump once more, as high as from the ground. Then you can do it a second time.
  - Run off a bank, jump, and press jump again each time just before you touch the water. That gets you over about 12 blocks of water. You keep your speed, and each jump turns a little to where you steer.
  - The water has to be the first thing below your feet, at most 8 blocks down. Flowing water, water plants and bubble columns count too. It does not work while you are under water.
  - Each press is one jump, so holding the key does nothing.
- **Both jumps come back** as soon as you stand on something solid, also on ice, a lily pad or a boat, or after 3 seconds in the water.
- A jump off the water takes your fall away: after a long fall above water, press jump before you hit it, and land on the bank unharmed.
- Each one makes you as hungry as a jump from the ground. The boots don't wear out from it.
- With an elytra, the key jumps off the water first and opens the elytra after that. Above land, and high above the water, it opens at once as always. In creative mode, two quick presses still make you fly.
- Otherwise they are like iron boots: as much protection, as durable, and they take the same enchantments and armor trims. Purest iron ingots repair them in an anvil. Mobs can wear them, but only players jump with them.

### Purest Iron Apples

What golden apples are for staying alive, these are for fighting. In everything but their effects they are the same: you can eat them with a full stomach, as fast, and they fill you up as much.

| For 2 minutes, unless it says something else | Purest Iron Apple | Enchanted Purest Iron Apple |
| --- | --- | --- |
| Strength | I | II |
| Speed | I | II |
| Haste | | I, for 5 minutes |
| Jump Boost | | I, for 5 minutes |
| Silver Hunger | 2 silver drumsticks | 8 silver drumsticks |

- **Purest Iron Apple:** 8 purest iron ingots around an apple, like a golden apple. **Nobody can craft the enchanted one.** You only find it.
- **Both are wherever golden ones are:** in the same chests, vaults and other loot, as many of them and as often. They come on top of everything else there, so nothing else gets rarer. Mushroom huts have them too. Chests that somebody has opened already stay as they are.
- **Silver Hunger** is to your hunger what the yellow hearts of golden apples are to your health. The silver drumsticks are in a row above the normal ones (on a horse below its hearts), and whatever makes you hungry takes them first: running, jumping, fighting, healing, throwing Thor's Hammer, and blocking and dashing with katanas.
  - Meanwhile your normal hunger stays as it is, and so does your saturation. You can also run, block and dash with an empty stomach, and you don't starve.
  - To heal you still need normal food. And silver doesn't stop you from eating.
  - Two apples don't add up. Another one fills the silver up again and starts its 2 minutes, but a regular one never takes anything away from an enchanted one. Milk and dying end it.
- Strength makes each hit with a katana 3 points stronger for each level, like hits with any other weapon, and each cut of a dash too.
- They give no regeneration and no yellow hearts. But you can eat a golden one too, and then you have the effects of both.
- **Everybody who takes golden apples takes these too:** the regular one cures zombie villagers with Weakness, and horses, donkeys and mules eat both, to calm down, heal, grow up and have foals. Piglins don't care for them, because they aren't gold.
- An enchanted one and paper make the same banner pattern as with an enchanted golden apple. Leaping gear still needs a golden one.

## Installing

Put the jar in your `mods` folder with [Fabric Loader](https://fabricmc.net/use/).
[Fabric API](https://modrinth.com/mod/fabric-api) is required. In multiplayer, the server and every
player need the mod.

### Worlds from an older version

Put the new jar in the place of the old one and open your world. Everything is still there: chests, armor with its names
and enchantments, mobs on leads, and hammers that were in the air. Land that you have seen stays as it is. Coffee trees grow
right behind it, and the first cafés, ferrite caves, Colories and corn mazes come about 200 blocks further out.

Copy your world before you do that, because there is no way back: an older version doesn't know the new blocks, items and
creatures, and they are gone when you open the world with it.

## Building

Needs Java 25. `./gradlew build` puts the jar in `build/libs/` and runs the in-game tests.
`./gradlew runProductionClientGameTest` plays through the features in a real client and saves screenshots to
`build/run/clientGameTest/screenshots/`. The part with the barista needs the jar of Villagers and Buckets, which
`./gradlew assemble` builds in the folder `villager-buckets`: add `-PwithMod=<jar>`.
The folder `old-world` has a small mod that fills a world with the last release and checks it with the new version, and measures how
fast both are. It runs on GitHub when the commit message has `[test old world]` in it. See `old-world/run.sh`.
