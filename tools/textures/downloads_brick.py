"""Draws the Downloads room's wall, glazed brick in a running bond, as one repeat (6 bricks x 12 courses).

python tools/textures/downloads_brick.py app/src/main/res/drawable-nodpi/downloads_brick.webp
"""
import sys

import numpy as np
from PIL import Image

BRICK_W, BRICK_H, COLS, ROWS, JOINT = 162, 54, 6, 12, 5
W, H = BRICK_W * COLS, BRICK_H * ROWS
rng = np.random.default_rng(1887)


def noise(cell):
    """Smooth noise in -1..1 that repeats with the texture."""
    n = rng.random((max(2, H // cell), max(2, W // cell))).astype(np.float32)
    im = Image.fromarray(np.uint8(np.tile(n, (3, 3)) * 255)).resize((W * 3, H * 3), Image.BICUBIC)
    a = np.asarray(im, np.float32)[H:2 * H, W:2 * W] / 255
    return (a - a.mean()) * 2


ys, xs = np.mgrid[0:H, 0:W].astype(np.float32)
row = (ys // BRICK_H).astype(int)
sx = (xs + (row % 2) * BRICK_W / 2) % W
col = (sx // BRICK_W).astype(int)
bx, by = sx % BRICK_W, ys % BRICK_H
# How far inside its brick a pixel is, with rounded corners.
hw, hh, r = (BRICK_W - JOINT) / 2, (BRICK_H - JOINT) / 2, 5
dx, dy = np.abs(bx + .5 - BRICK_W / 2) - (hw - r), np.abs(by + .5 - BRICK_H / 2) - (hh - r)
inside = r - np.hypot(np.maximum(dx, 0), np.maximum(dy, 0)) - np.minimum(np.maximum(dx, dy), 0)
face = np.clip(inside, 0, 1)[..., None]

tone = rng.normal(1, .075, (ROWS, COLS)).clip(.84, 1.16)
tone[rng.random((ROWS, COLS)) < .06] *= .78  # a few burnt ones
hue = rng.normal(0, .35, (ROWS, COLS)).clip(-.7, .7)
base = np.array([50, 86, 108], np.float32) + hue[row, col][..., None] * np.array([-3, 5, -3], np.float32)
k = tone[row, col] * (1 + .10 * noise(40) + .05 * noise(9) + .03 * noise(3))
# The glaze: a soft sheen high on each brick, a bright upper edge, a dark lower one.
k *= 1 + .16 * np.exp(-((by / BRICK_H - .3) / .16) ** 2) * (1 + .5 * noise(60))
edge = np.exp(-np.clip(inside, 0, None) / 2.2)
k *= 1 + edge * np.where(by < BRICK_H / 2, .55, -.45)
brick = base * k[..., None]
joint = np.array([17, 25, 31], np.float32) * (1 + .25 * noise(3))[..., None]
rgb = joint * (1 - face) + brick * face
im = Image.fromarray(np.uint8(rgb.clip(0, 255)))
im.save(sys.argv[1], quality=88, method=6)
print(im.size)
