// The trees that grow from a sapling in the Java game, block by block the same: oak, birch, spruce and acacia, also the large ones.
import { Plan } from "./plants.js";

/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {{at: Vector3, more: number, wide: boolean}} Crown where leaves go, how much wider than usual they are, and whether the trunk below is two blocks wide */

/** A random whole number below n. @param {number} n */
export const under = (n) => Math.floor(Math.random() * n);
/** A random whole number between both, these included. @param {number} low @param {number} high */
export const between = (low, high) => low + under(high - low + 1);
/** @param {Vector3} a */
export const moved = (a, x = 0, y = 0, z = 0) => ({ x: a.x + x, y: a.y + y, z: a.z + z });

const DIRT = new Set(["dirt", "coarse_dirt", "podzol", "dirt_with_roots", "moss_block", "pale_moss_block", "mud", "muddy_mangrove_roots"].map((name) => `minecraft:${name}`));
const WITH_GRASS = new Set([...DIRT, "minecraft:grass_block", "minecraft:mycelium"]);
const SIDEWAYS = [[1, 0], [-1, 0], [0, 1], [0, -1]];

class Tree {
    /** @param {Plan} plan @param {string} wood */
    constructor(plan, wood) {
        this.plan = plan;
        this.foot = plan.foot;
        this.logs = `minecraft:${wood}_log`;
        this.leaves = `minecraft:${wood}_leaves`;
    }

    /** Wood grows through leaves and other wood. @param {Vector3} place */
    hasRoom(place) {
        return this.plan.isFree(place) || this.plan.typeAt(place).endsWith("_log");
    }

    /**
     * How high the trunk can get, or -1 if this is not enough. size says how much room the tree needs around each block of the trunk.
     * @param {number} height
     * @param {(y: number) => number} size
     * @param {number} [least] the tree can also be lower, but not lower than this
     */
    room(height, size, least = height) {
        for (let y = 0; y <= height + 1; y++) {
            const wide = size(y);
            for (let x = -wide; x <= wide; x++) for (let z = -wide; z <= wide; z++) if (!this.hasRoom(moved(this.foot, x, y, z))) return y - 2 >= least ? y - 2 : -1;
        }
        return height;
    }

    /** The ground below a trunk turns to dirt. @param {Vector3} place */
    ground(place) {
        if (!DIRT.has(this.plan.typeAt(place))) this.plan.put(place, "minecraft:dirt");
    }

    /** @param {Vector3} place @param {"x" | "y" | "z"} [axis] @returns {boolean} whether it has grown */
    log(place, axis = "y") {
        if (!this.plan.isFree(place)) return false;
        this.plan.put(place, this.logs, { pillar_axis: axis });
        return true;
    }

    /**
     * One flat layer of leaves. skips says which ones are missing, from how far they are from the trunk in both directions.
     * @param {Vector3} center
     * @param {number} radius
     * @param {number} y
     * @param {boolean} wide
     * @param {(x: number, z: number) => boolean} skips
     */
    layer(center, radius, y, wide, skips) {
        const end = radius + (wide ? 1 : 0);
        for (let x = -radius; x <= end; x++) {
            for (let z = -radius; z <= end; z++) {
                const far = wide ? [Math.min(Math.abs(x), Math.abs(x - 1)), Math.min(Math.abs(z), Math.abs(z - 1))] : [Math.abs(x), Math.abs(z)];
                const place = moved(center, x, y, z);
                if (!skips(far[0], far[1]) && this.plan.isFree(place)) this.plan.put(place, this.leaves);
            }
        }
    }

    /** @param {number} height */
    trunk(height) {
        this.ground(moved(this.foot, 0, -1));
        for (let y = 0; y < height; y++) this.log(moved(this.foot, 0, y));
        return moved(this.foot, 0, height);
    }

    /** The round crown of oaks and birches. @param {Vector3} top */
    blob(top) {
        for (let y = 0; y >= -3; y--) {
            const radius = y < -1 ? 2 : 1;
            this.layer(top, radius, y, false, (x, z) => x === radius && z === radius && (y === 0 || under(2) === 0));
        }
    }
}

/** @param {Plan} plan @param {string} wood @param {number} least */
function round(plan, wood, least) {
    const tree = new Tree(plan, wood);
    const height = least + under(3);
    if (tree.room(height, (y) => (y < 1 ? 0 : 1)) < 0) return false;
    tree.blob(tree.trunk(height));
    return true;
}

/** An oak with branches. @param {Plan} plan */
function largeOak(plan) {
    const tree = new Tree(plan, "oak");
    const { foot } = plan;
    const free = tree.room(3 + under(12), () => 0, 4);
    if (free < 0) return false;
    const height = free + 2;
    const trunk = Math.floor(height * 0.618);
    tree.ground(moved(foot, 0, -1));

    /** A row of logs from one place to another, or only a look whether there is room for it. @param {Vector3} from @param {Vector3} to @param {boolean} grows */
    const limb = (from, to, grows) => {
        const way = { x: to.x - from.x, y: to.y - from.y, z: to.z - from.z };
        const steps = Math.max(Math.abs(way.x), Math.abs(way.y), Math.abs(way.z));
        for (let i = 0; i <= steps; i++) {
            const part = steps ? i / steps : 0;
            const x = Math.floor(0.5 + way.x * part);
            const z = Math.floor(0.5 + way.z * part);
            const place = moved(from, x, Math.floor(0.5 + way.y * part), z);
            if (!grows && !tree.hasRoom(place)) return false;
            if (grows) tree.log(place, !x && !z ? "y" : Math.abs(x) >= Math.abs(z) ? "x" : "z");
        }
        return true;
    };

    /** @type {{at: Vector3, branch: number}[]} */
    const crowns = [{ at: moved(foot, 0, height - 5), branch: foot.y + trunk }];
    for (let y = height - 5; y >= 0; y--) {
        const half = height / 2;
        const off = half - y;
        // how wide the whole tree is at this height
        const shape = y < height * 0.3 ? -1 : Math.abs(off) >= half ? 0 : Math.sqrt(half * half - off * off) * 0.5;
        if (shape < 0) continue;
        const far = shape * (Math.random() + 0.328);
        const angle = Math.random() * 2 * Math.PI;
        const at = moved(foot, Math.floor(far * Math.sin(angle) + 0.5), y - 1, Math.floor(far * Math.cos(angle) + 0.5));
        if (!limb(at, moved(at, 0, 5), false)) continue;
        const branch = Math.min(foot.y + trunk, Math.trunc(at.y - Math.hypot(foot.x - at.x, foot.z - at.z) * 0.381));
        if (limb({ ...foot, y: branch }, at, false)) crowns.push({ at, branch });
    }
    limb(foot, moved(foot, 0, trunk), true);
    for (const { at, branch } of crowns) {
        if (branch - foot.y < height * 0.2) continue;
        const from = { ...foot, y: branch };
        if (from.x !== at.x || from.y !== at.y || from.z !== at.z) limb(from, at, true);
    }
    for (const { at, branch } of crowns) {
        if (branch - foot.y < height * 0.2) continue;
        for (let y = 4; y >= 0; y--) {
            const radius = y === 4 || y === 0 ? 2 : 3;
            tree.layer(at, radius, y, false, (x, z) => (x + 0.5) ** 2 + (z + 0.5) ** 2 > radius * radius);
        }
    }
    return true;
}

/** @param {Plan} plan */
function spruce(plan) {
    const tree = new Tree(plan, "spruce");
    const height = 5 + under(3) + under(2);
    const crown = Math.max(4, height - between(1, 2));
    const widest = between(2, 3);
    if (tree.room(height, (y) => (y < 2 ? 0 : 2)) < 0) return false;
    const top = tree.trunk(height);
    let radius = under(2);
    let limit = 1;
    let next = 0;
    for (let y = between(0, 2); y >= -crown; y--) {
        const now = radius;
        tree.layer(top, now, y, false, (x, z) => x === now && z === now && now > 0);
        if (radius >= limit) {
            radius = next;
            next = 1;
            limit = Math.min(limit + 1, widest);
        } else radius++;
    }
    return true;
}

/** A giant spruce with a trunk of four logs. Half of them have leaves only at the top. @param {Plan} plan */
function giantSpruce(plan) {
    const tree = new Tree(plan, "spruce");
    const { foot } = plan;
    const height = 13 + under(3) + under(15);
    const crown = under(2) ? between(13, 17) : between(3, 7);
    if (tree.room(height, (y) => (y < 1 ? 1 : 2)) < 0) return false;
    const four = [[0, 0], [1, 0], [0, 1], [1, 1]];
    for (const [x, z] of four) tree.ground(moved(foot, x, -1, z));
    for (let y = 0; y < height; y++) for (const [x, z] of four) if (y < height - 1 || (!x && !z)) tree.log(moved(foot, x, y, z));
    let last = 0;
    for (let down = crown; down >= 0; down--) {
        const top = moved(foot, 0, height - down);
        const usual = Math.floor(down / crown * 3.5);
        const radius = down > 0 && usual === last && top.y % 2 === 0 ? usual + 1 : usual;
        tree.layer(top, radius, 0, true, (x, z) => x + z >= 7 || x * x + z * z > radius * radius);
        last = usual;
    }
    for (const [x, z] of four) podzol(plan, moved(foot, x, 0, z));
    return true;
}

/** Grass and dirt around a giant spruce turn to podzol. @param {Plan} plan @param {Vector3} at */
function podzol(plan, at) {
    /** @param {Vector3} center */
    const circle = (center) => {
        for (let x = -2; x <= 2; x++) {
            for (let z = -2; z <= 2; z++) {
                if (Math.abs(x) === 2 && Math.abs(z) === 2) continue;
                for (let y = 2; y >= -3; y--) {
                    const place = moved(center, x, y, z);
                    const type = plan.typeAt(place);
                    if (WITH_GRASS.has(type)) plan.put(place, "minecraft:podzol");
                    if (WITH_GRASS.has(type) || (type !== "minecraft:air" && y < 0)) break;
                }
            }
        }
    };
    for (const [x, z] of [[-1, -1], [2, -1], [-1, 2], [2, 2]]) circle(moved(at, x, 0, z));
    for (let i = 0; i < 5; i++) {
        const x = under(8);
        const z = under(8);
        if (x === 0 || x === 7 || z === 0 || z === 7) circle(moved(at, x - 3, 0, z - 3));
    }
}

/** @param {Plan} plan */
function acacia(plan) {
    const tree = new Tree(plan, "acacia");
    const { foot } = plan;
    const height = 5 + under(3) + under(3);
    if (tree.room(height, (y) => (y < 1 ? 0 : 2)) < 0) return false;
    tree.ground(moved(foot, 0, -1));
    /** @type {{at: Vector3, more: number}[]} */
    const crowns = [];
    const way = under(4);
    const bend = height - under(4) - 1;
    let steps = 3 - under(3);
    let at = foot;
    let top;
    for (let y = 0; y < height; y++) {
        at = moved(at, 0, y ? 1 : 0);
        if (y >= bend && steps > 0) {
            at = moved(at, SIDEWAYS[way][0], 0, SIDEWAYS[way][1]);
            steps--;
        }
        if (tree.log(at)) top = moved(at, 0, 1);
    }
    if (top) crowns.push({ at: top, more: 1 });
    const other = under(4);
    if (other !== way) {
        top = undefined;
        at = foot;
        const start = bend - under(2) - 1;
        let left = 1 + under(3);
        for (let y = start; y < height && left > 0; y++, left--) {
            if (y < 1) continue;
            at = { x: at.x + SIDEWAYS[other][0], y: foot.y + y, z: at.z + SIDEWAYS[other][1] };
            if (tree.log(at)) top = moved(at, 0, 1);
        }
        if (top) crowns.push({ at: top, more: 0 });
    }
    for (const crown of crowns) {
        const corners = (/** @type {number} */ radius) => (/** @type {number} */ x, /** @type {number} */ z) => x === radius && z === radius && radius > 0;
        tree.layer(crown.at, 2 + crown.more, -1, false, corners(2 + crown.more));
        tree.layer(crown.at, 1, 0, false, (x, z) => (x > 1 || z > 1) && x !== 0 && z !== 0);
        tree.layer(crown.at, 1 + crown.more, 0, false, (x, z) => (x > 1 || z > 1) && x !== 0 && z !== 0);
    }
    return true;
}

/**
 * Plans a random tree. Spruces with room for a trunk of four logs become giant ones.
 * @param {Plan} plan
 * @param {() => Vector3 | undefined} wideFoot the corner of four blocks that a giant spruce can stand on
 */
export function planTree(plan, wideFoot) {
    switch (under(4)) {
        case 0: return under(10) ? round(plan, "oak", 4) : largeOak(plan);
        case 1: return round(plan, "birch", 5);
        case 2: {
            const foot = wideFoot();
            if (!foot) return spruce(plan);
            plan.foot = foot;
            return giantSpruce(plan);
        }
        default: return acacia(plan);
    }
}
