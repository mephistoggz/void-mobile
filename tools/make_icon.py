"""Builds the Android icon files from the Void icon (docs/icon.png of mephistoggz/void-music).

Usage: python3 tools/make_icon.py <icon.png> app/src/main/res <preview folder> 28 90
Needs Pillow and NumPy. The last two numbers are the brightness range that becomes the
one-colour shape used for the status bar and themed icons."""
import sys, os
import numpy as np
from PIL import Image, ImageFilter

src, res, preview = sys.argv[1], sys.argv[2], sys.argv[3]
LO, HI = float(sys.argv[4]), float(sys.argv[5])
im = Image.open(src).convert('RGBA')
TILE = 855.0            # width of the dark tile in the source, which the launcher's mask replaces
CX, CY = 510.5, 511.5   # its centre
SIDE = 1154             # 108dp when the tile is 80dp: the launcher shows the middle 72dp, so its
                        # mask cuts inside the tile's own rounded corners and rim

# Place the source on a 108dp canvas with the tile centred.
canvas = Image.new('RGBA', (SIDE, SIDE), (0, 0, 0, 0))
canvas.paste(im, (round(SIDE / 2 - CX), round(SIDE / 2 - CY)))
rgba = np.asarray(canvas).astype(np.float64) / 255
alpha = rgba[..., 3]

# Launchers cut their own shape, so the tile has to run past its rounded corners: continue its
# edge colours outwards (normalised blur at growing radii), leaving every original pixel as is.
known = np.asarray(Image.fromarray((alpha >= 1).astype(np.uint8) * 255).filter(ImageFilter.MinFilter(41))) / 255.0
GAIN = 5.0   # the tile is nearly black; blur it brightened so 8-bit steps do not show as bands
def blur(a, radius):
    return np.asarray(Image.fromarray(np.clip(a * 255, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(radius))) / 255.0
fill = np.clip(rgba[..., :3] * GAIN, 0, 1) * known[..., None]
have = known.copy()
for radius in (8, 16, 32, 64, 128, 256, 512):
    if have.min() > 0: break
    w = blur(have, radius)
    grown = np.stack([blur(fill[..., c] * have, radius) for c in range(3)], -1)
    new = (have == 0) & (w > 0.03)
    fill[new] = grown[new] / w[new][:, None]
    have[new] = 1
fill[have == 0] = fill[have == 1].mean(axis=0)
soft = np.stack([blur(fill[..., c], 24) for c in range(3)], -1)
fill = np.where(known[..., None] > 0, fill, soft) / GAIN
full = rgba[..., :3] * alpha[..., None] + fill * (1 - alpha[..., None])
foreground = Image.fromarray((np.clip(full, 0, 1) * 255).round().astype(np.uint8), 'RGB')

# One-colour version for the status bar and themed icons: the light of the eclipse becomes the shape.
lum = np.asarray(canvas.convert('L')).astype(np.float64) * alpha
shape = np.clip((lum - LO) / (HI - LO), 0, 1)
shape = shape * shape * (3 - 2 * shape)
# Only the eclipse counts, not the faint rim of the tile around it.
yy, xx = np.mgrid[0:SIDE, 0:SIDE]
reach = np.hypot(xx - (SIDE / 2 + 515 - CX), yy - (SIDE / 2 + 509 - CY))
shape = shape * np.clip((300 - reach) / 20, 0, 1)
ys, xs = np.where(shape > 0.5)
box = (xs.min(), ys.min(), xs.max() + 1, ys.max() + 1)
white = np.zeros((SIDE, SIDE, 4), np.uint8); white[..., :3] = 255; white[..., 3] = (shape * 255).round()
mono = Image.fromarray(white, 'RGBA')

def save(image, folder, name, px):
    os.makedirs(os.path.join(res, folder), exist_ok=True)
    image.resize((px, px), Image.LANCZOS).save(os.path.join(res, folder, name), optimize=True)

for density, scale in (('mdpi', 1), ('hdpi', 1.5), ('xhdpi', 2), ('xxhdpi', 3), ('xxxhdpi', 4)):
    save(foreground, f'drawable-{density}', 'ic_launcher_foreground.png', round(108 * scale))
    save(mono, f'drawable-{density}', 'ic_launcher_monochrome.png', round(108 * scale))
    # Status bar icon: the shape alone, filling 22 of the 24dp.
    side = max(box[2] - box[0], box[3] - box[1]); mx = (box[0] + box[2]) / 2; my = (box[1] + box[3]) / 2
    half = side / 2 * 24 / 22
    crop = mono.crop((round(mx - half), round(my - half), round(mx + half), round(my + half)))
    save(crop, f'drawable-{density}', 'ic_stat_nocturne.png', round(24 * scale))

foreground.save(os.path.join(preview, 'foreground.png'))
dark = Image.new('RGBA', (SIDE, SIDE), (40, 60, 90, 255)); dark.alpha_composite(mono); dark.save(os.path.join(preview, 'mono.png'))
print('shape box', box)
