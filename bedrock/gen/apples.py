"""Purest iron apples."""


def build(pack):
    pack.behavior("loot_tables/quality_of_life/test_chest.json", {"pools": [{"rolls": 1, "entries": [
        {"type": "item", "name": "minecraft:chest", "weight": 1, "functions": [{"function": "fill_container", "loot_table": f"loot_tables/chests/{name}.json"}]}]} for name in ("abandoned_mineshaft", "woodland_mansion")]})
