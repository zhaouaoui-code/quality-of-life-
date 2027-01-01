// What the tests of the gremlins share.
import { system } from "@minecraft/server";

const Q = "quality_of_life:";

let asked = 0;
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== `${Q}gremlins_answer`) return;
    const answer = JSON.parse(message);
    answers.set(answer.number, answer);
}, { namespaces: ["quality_of_life"] });

/** Asks the add-on something, see scripts/gremlins/hooks.js. */
export async function ask(t, what, question = {}) {
    const number = ++asked;
    system.sendScriptEvent(`${Q}gremlins_ask`, JSON.stringify({ number, what, dimension: t.dimension.id.replace("minecraft:", ""), ...question }));
    await t.until(() => answers.has(number), question.patience ?? 1200, `an answer to ${what}`);
    const answer = answers.get(number);
    answers.delete(number);
    if (answer.error) throw new Error(`${what}: ${answer.error}`);
    return answer;
}
