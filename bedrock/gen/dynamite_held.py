"""How an item with a model of its own lies in the hand of a player, as in Java.

Java says it in the "display" of an item model, relative to the hand or to the eyes. Bedrock needs the movement of a bone that hangs on the hand of the player model.
The numbers of the player model are those of player.entity.json and animation.player.first_person.empty_hand of the normal game: the eyes are at (0, 24, 0) and look along +z there.
"""
import math

import numpy as np

# Bedrock turns x and y the other way around than usual, and its x goes to the left
FLIP = np.array([-1, 1, 1])
ANGLES = np.array([-1, -1, 1])
# The point of an item model that lies on the bone of the hand
HOOK = np.array([0, 24, 0], float)


def turn(angles):
    """First around x, then y, then z, in degrees."""
    x, y, z = (math.radians(a) for a in angles)
    around_x = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    around_y = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    around_z = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return around_z @ around_y @ around_x


def turn_java(angles):
    """Java does it in the other order."""
    return turn((angles[0], 0, 0)) @ turn((0, angles[1], 0)) @ turn((0, 0, angles[2]))


def angles_of(matrix):
    """The opposite of turn()."""
    y = math.asin(max(-1.0, min(1.0, -matrix[2, 0])))
    return [math.degrees(a) for a in (math.atan2(matrix[2, 1], matrix[2, 2]), y, math.atan2(matrix[1, 0], matrix[0, 0]))]


def bone(pivot, position=(0, 0, 0), rotation=(0, 0, 0)):
    pivot = np.array(pivot, float) * FLIP
    matrix = turn(np.array(rotation, float) * ANGLES)
    return matrix, pivot + np.array(position, float) * FLIP - matrix @ pivot


def join(a, b):
    return a[0] @ b[0], a[0] @ b[1] + a[1]


ITEM_BONE = np.array([-6, 15, 1], float)
ON_HAND = (np.eye(3), (ITEM_BONE - HOOK) * FLIP)
THIRD_PERSON = ON_HAND
FIRST_PERSON = join(join(bone((-5, 22, 0), (13.5, -10, 12), (95, -45, 115)), bone(ITEM_BONE, (0, 0, -1))), ON_HAND)
# The same for the left hand, whose arm isn't turned in the first person
LEFT_ITEM_BONE = np.array([6, 15, 1], float)
ON_LEFT_HAND = (np.eye(3), (LEFT_ITEM_BONE - HOOK) * FLIP)
LEFT_FIRST_PERSON = join(bone(LEFT_ITEM_BONE, (0, 0, -1)), ON_LEFT_HAND)


def moves(display, first_person, left=False):
    """The values for an animation of the bone that holds the model. The middle of the model (8, 8, 8 in Java) has to be at HOOK. display: what Java says for that hand, where the numbers of the left one are mirrored."""
    side = -1 if left else 1
    shift = np.array(display.get("translation", (0, 0, 0)), float) * (side, 1, 1)
    rotation = turn_java(np.array(display.get("rotation", (0, 0, 0)), float) * (1, side, side))
    if first_person:
        # Java puts it there from the eyes, which look along -z
        flip = np.diag([-1.0, 1.0, -1.0])
        wanted = flip @ rotation, flip @ (16 * np.array([side * 0.56, -0.52, -0.72]) + shift) + HOOK
        hand = LEFT_FIRST_PERSON if left else FIRST_PERSON
    else:
        # Java hangs it on the arm like this, with y down and the shoulder at (-5, 2, 0), or at (5, 2, 0) on the left
        swing = np.array([[-1.0, 0, 0], [0, 0, -1.0], [0, -1.0, 0]])
        place = swing @ (np.array([side * 1.0, 2, -10]) + shift) + np.array([side * -5.0, 2, 0])
        mirror = np.diag([-1.0, -1.0, 1.0])
        wanted = mirror @ swing @ rotation, mirror @ place + np.array([0, 24.0, 0])
        hand = ON_LEFT_HAND if left else THIRD_PERSON
    back = np.linalg.inv(hand[0])
    matrix = back @ wanted[0]
    position = (back @ (wanted[1] - hand[1]) - HOOK) * FLIP
    return {"position": [round(float(v), 3) for v in position], "rotation": [round(float(a), 3) for a in np.array(angles_of(matrix)) * ANGLES],
            "scale": display.get("scale", [1, 1, 1])[0]}
