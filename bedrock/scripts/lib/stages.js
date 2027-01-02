/** @type {Record<string, number>} */
let all = {};
/** @template V @param {string} name @param {Generator<void, V, void>} job @returns {Generator<void, V, void>} */
export function* T(name, job) {
    for (;;) {
        const start = Date.now(), { done, value } = job.next();
        all[name] = (all[name] ?? 0) + Date.now() - start;
        if (done) return value;
        yield;
    }
}
export const told = () => { const text = JSON.stringify(all); all = {}; return text; };
