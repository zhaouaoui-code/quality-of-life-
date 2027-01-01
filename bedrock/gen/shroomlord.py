"""The mushroom hut, the Shroomlord and the Spore Chestplate."""
from . import shroomlord_chestplate, shroomlord_heart, shroomlord_hut, shroomlord_looks, shroomlord_mobs, shroomlord_particles
from .lib import NS


def build(pack):
    shroomlord_heart.build(pack)
    shroomlord_hut.build(pack)
    shroomlord_looks.build(pack)
    shroomlord_mobs.build(pack)
    shroomlord_particles.build(pack)
    shroomlord_chestplate.build(pack)
    texts = f"commands.{NS}.mushroom_hut"
    for name in ("success", "not_found", "blocked"):
        pack.name(f"{texts}.{name}", pack.java_names[f"{texts}.{name}"])
    pack.name(f"{texts}.description", "Brings you to the door of the nearest mushroom hut")
    pack.name(f"{texts}.looking", "Looking for the nearest mushroom hut")
