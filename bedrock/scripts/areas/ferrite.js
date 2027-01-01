// Ferrite, thermite, and the caves below cherry groves.
import { begin } from "../ferrite/growing.js";
import { goOn } from "../ferrite/thermite.js";
import { every } from "../lib/ticks.js";
import "../ferrite/hooks.js";
import "../ferrite/way.js";
import "../ferrite/wrong_tool.js";

begin();
every(20, goOn);
