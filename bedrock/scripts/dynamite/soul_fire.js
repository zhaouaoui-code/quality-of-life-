// Soul fire from an explosion. The game's own only burns on soul sand and soil, and forever. This burns anywhere, but not for long.
import { EntityDamageCause, system } from "@minecraft/server";
import { blockBelow, playSound, showParticle } from "../lib/places.js";
import { isThing } from "../lib/who.js";
import { isSturdy } from "./matter.js";

/** Twice as much as normal fire, like the game's own soul fire. */
const DAMAGE = 2;
/** Items burn at once, except those that fire can't hurt: the game spares them by itself. */
const DAMAGE_TO_ITEMS = 10;
/** In ticks. Normal fire goes out after about as long on stone. */
const SHORTEST = 300;
const LONGEST = 500;
const BURNS_ON = 8;

/** Something else may have taken its place. @param {import("@minecraft/server").Block} block */
const burns = (block) => block.typeId === "quality_of_life:fading_soul_fire";

system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    blockComponentRegistry.registerCustomComponent("quality_of_life:fading_soul_fire", {
        onPlace({ block }) {
            block.scheduleNamedTick("fade", SHORTEST + Math.floor(Math.random() * (LONGEST - SHORTEST + 1)));
        },
        onNamedTick({ block }) {
            if (burns(block)) block.setType("minecraft:air");
        },
        onNeighborChanged({ block }) {
            const ground = burns(block) ? blockBelow(block) : undefined;
            if (ground && !isSturdy(ground)) block.setType("minecraft:air");
        },
        onPlayerBreak({ block, dimension }) {
            playSound(dimension, "random.fizz", block.center(), { volume: 0.5, pitch: 2.6 });
        },
        onTick({ block, dimension }) {
            if (!burns(block)) return;
            const { x, y, z } = block.location;
            if (Math.random() < 0.4) showParticle(dimension, "minecraft:basic_smoke_particle", { x: x + Math.random(), y: y + 0.5 + Math.random() / 2, z: z + Math.random() });
            if (Math.random() < 0.08) playSound(dimension, "fire.fire", block.center(), { volume: 1 + Math.random(), pitch: 0.3 + Math.random() * 0.7 });
            for (const entity of dimension.getEntities({ location: block.location, volume: { x: 0.999, y: 0.999, z: 0.999 } })) {
                if (isThing(entity)) continue;
                const damage = entity.typeId === "minecraft:item" ? DAMAGE_TO_ITEMS : DAMAGE;
                if (entity.applyDamage(damage, { cause: EntityDamageCause.fire })) entity.setOnFire(BURNS_ON, true);
            }
        },
    });
});
