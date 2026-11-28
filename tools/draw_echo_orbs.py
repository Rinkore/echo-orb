"""Regenerate the Echo Orb sprites and soundscape (requires Pillow, NumPy, soundfile)."""

import json
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw
import soundfile as sf

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/echo_orb'
STYLES = {
    'consumable': ('551D27', 'B24A32', 'FF9D50', 'FFF0AB'),
    'apprentice': ('102931', '23746C', '46DCC5', 'D5FFF3'),
    'resonant': ('241D48', '5D409F', 'B39BFF', 'F4D6FF'),
    'void': ('18142C', '542757', 'E77BDD', 'BDDFFF'),
}


def rgb(hex_color):
    return tuple(bytes.fromhex(hex_color))


def save(image, path):
    path = ROOT / path
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)


def json_asset(path, content):
    path = ROOT / path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(content, indent=2) + '\n', encoding='utf-8')


def art(style):
    idx = tuple(STYLES).index(style)
    dark, mid, light, bright = [rgb(c) for c in STYLES[style]]
    body = Image.new('RGBA', (32, 32))
    draw = ImageDraw.Draw(body)
    for y in range(32):
        for x in range(32):
            dx, dy = x - 15.5, y - 15.5
            r = math.hypot(dx, dy)
            if r > 10.9:
                continue
            angle = math.atan2(dy, dx)
            if r > 10.0:
                tone = (14, 15, 26)
            elif r > 8.8:
                tone = (light if dx + dy < 3 else mid)
            elif r > 7.4:
                tone = dark if math.cos(3 * angle + idx) > -0.25 else mid
            else:
                sector = math.cos(angle + math.pi * 0.72) * 0.55 + math.sin(r * 1.18 + idx) * 0.45
                t = max(0.08, min(0.85, 0.45 + sector * 0.45 - r * 0.024))
                tone = tuple(round(a * (1 - t) + b * t) for a, b in zip(dark, mid))
            draw.point((x, y), tone + (255,))
    draw.arc((7, 7, 24, 24), 198, 271, fill=bright, width=1)
    draw.arc((7, 7, 24, 24), 8, 62, fill=light, width=1)
    if style == 'consumable':
        # Volatile orange lens: off-center crack and fragments.
        draw.line([(15, 7), (13, 12), (16, 14), (13, 17), (18, 18), (17, 23)], fill=light, width=2)
        draw.line([(13, 12), (16, 14), (13, 17), (18, 18)], fill=bright, width=1)
        draw.line([(17, 18), (21, 16), (22, 13)], fill=light, width=1)
        draw.point((11, 20), bright)
    elif style == 'apprentice':
        # Simple coil: a square-cut teal lens inside an etched echo crescent.
        draw.arc((9, 9, 22, 22), 32, 308, fill=light, width=1)
        draw.polygon([(15, 11), (20, 15), (16, 20), (11, 16)], fill=mid, outline=light)
        draw.polygon([(15, 13), (18, 15), (15, 18), (13, 15)], fill=bright)
        draw.point((20, 13), bright)
    elif style == 'resonant':
        # Tuning fork glyph with twin chimes and a pink harmonic core.
        draw.arc((9, 9, 22, 22), 22, 159, fill=light, width=1)
        draw.arc((9, 9, 22, 22), 201, 338, fill=light, width=1)
        draw.line([(12, 11), (12, 15), (15, 18), (15, 21)], fill=light, width=2)
        draw.line([(19, 11), (19, 15), (16, 18), (16, 21)], fill=light, width=2)
        draw.line([(12, 11), (12, 15), (15, 18), (19, 15), (19, 11)], fill=bright, width=1)
        draw.point((15, 13), bright)
    else:
        # An eclipse with an offset horizon and a pinprick of blue starlight.
        draw.ellipse((9, 9, 22, 22), fill=mid, outline=light)
        draw.ellipse((11, 10, 21, 20), fill=(8, 10, 23))
        draw.arc((9, 9, 22, 22), 25, 185, fill=bright, width=1)
        draw.line([(11, 20), (15, 21), (21, 18), (23, 15)], fill=light, width=1)
        draw.point((15, 13), bright)
        draw.point((18, 16), light)

    # Cutout body is shared with a larger, clearer inventory silhouette.
    box = (4, 4, 28, 28)
    save(body.crop(box).resize((32, 32), Image.Resampling.NEAREST), f'textures/entity/orb/{style}.png')
    icon = Image.new('RGBA', (32, 32))
    rings = ImageDraw.Draw(icon)
    rings.arc((1, 1, 30, 30), 18 + idx * 13, 139 + idx * 13, fill=mid, width=1)
    rings.arc((1, 1, 30, 30), 175 + idx * 13, 275 + idx * 13, fill=dark, width=1)
    rings.arc((3, 3, 28, 28), 74 + idx * 13, 158 + idx * 13, fill=light, width=1)
    rings.arc((3, 3, 28, 28), 225 + idx * 13, 299 + idx * 13, fill=mid, width=1)
    for x, y in [(5 - idx % 2, 7), (25 + idx % 2, 24), (24, 5 + idx)]:
        rings.line([(x - 1, y), (x + 1, y)], fill=mid, width=1)
        rings.point((x, y), bright)
    icon.alpha_composite(body)
    save(icon, f'textures/item/{style}_echo_orb.png')

    mote = Image.new('RGBA', (16, 16))
    d = ImageDraw.Draw(mote)
    d.polygon([(7, 1), (10, 5), (14, 7), (10, 10), (7, 14), (5, 10), (1, 7), (5, 5)], fill=light + (112,))
    d.polygon([(7, 3), (9, 6), (11, 7), (8, 9), (7, 11), (6, 9), (4, 7), (6, 6)], fill=light)
    d.polygon([(7, 5), (9, 7), (7, 9), (5, 7)], fill=bright)
    save(mote, f'textures/particle/{style}_mote.png')

    wave = Image.new('RGBA', (32, 32))
    d = ImageDraw.Draw(wave)
    d.arc((1, 1, 30, 30), 5 + idx * 15, 174 + idx * 15, fill=light + (148,), width=2)
    d.arc((1, 1, 30, 30), 192 + idx * 15, 345 + idx * 15, fill=light + (148,), width=2)
    d.arc((4, 4, 27, 27), 30 + idx * 15, 129 + idx * 15, fill=bright + (198,), width=1)
    d.arc((4, 4, 27, 27), 211 + idx * 15, 304 + idx * 15, fill=bright + (198,), width=1)
    d.arc((7, 7, 24, 24), 115 + idx * 15, 195 + idx * 15, fill=light + (100,), width=1)
    save(wave, f'textures/particle/{style}_wave.png')
    for kind in ['mote', 'wave']:
        json_asset(f'particles/{style}_{kind}.json', {'textures': [f'echo_orb:{style}_{kind}']})


RATE = 44100


def audio_patch(action, strike):
    rng = np.random.default_rng(0xEC40 + strike + list(EVENTS).index(action) * 97)
    duration, freq, sweep, sustain = EVENTS[action]
    t = np.arange(round(duration * RATE)) / RATE
    freq *= (1.0, 0.971, 1.041)[strike]
    base = np.zeros_like(t)
    for multiple, strength, decay in [(1.0, 0.64, 1.0), (2.01, 0.23, 0.61), (3.34, 0.085, 0.37), (4.19, 0.035, 0.20)]:
        phase = 2 * np.pi * freq * multiple * (t + sweep * t * t / (2 * duration))
        env = (1 - np.exp(-t / 0.0025)) * np.exp(-t / (sustain * decay))
        base += np.sin(phase + 0.38 * np.sin(2 * np.pi * freq * 0.54 * t) * np.exp(-8 * t)) * env * strength
    noise = rng.normal(0, 1, len(t))
    noise = np.convolve(noise, np.ones(11) / 11, mode='same')
    base += 0.085 * noise * np.exp(-t / (0.09 if action == 'fizzle' else 0.014))
    if action == 'recall':
        # An airy reverse bloom and the chime pull in opposite directions.
        base += 0.14 * np.sin(2 * np.pi * (154 * t + 525 * t * t)) * np.sin(np.pi * t / duration) ** 3
    wave = base.copy()
    for delay, gain in [(0.072, 0.29), (0.147, 0.18), (0.226, 0.11), (0.337, 0.055)]:
        offset = round((delay + 0.004 * strike) * RATE)
        smoothed = np.convolve(base, np.ones(9) / 9, mode='same')
        wave[offset:] += gain * smoothed[:-offset]
    wave *= np.minimum(1, np.minimum(t / 0.0025, (duration - t) / 0.065))
    waveform = (0.66 * wave / max(0.99, np.max(np.abs(wave)))).astype('float32')
    return waveform


EVENTS = {
    'launch': (0.52, 663, 0.21, 0.077),
    'bounce': (0.62, 507, -0.11, 0.101),
    'fizzle': (0.46, 181, -0.46, 0.053),
    'recall': (0.9, 454, 0.86, 0.185),
}


def main():
    for style in STYLES:
        art(style)
    save(Image.new('RGBA', (2, 2), (255, 255, 255, 255)), 'textures/entity/orb/white.png')
    all_sounds = {}
    for action in EVENTS:
        ids = []
        for take in range(3 if action == 'bounce' else 1):
            sound_id = f'orb/{action}' + (f'_{take + 1}' if action == 'bounce' else '')
            path = ROOT / f'sounds/{sound_id}.ogg'
            path.parent.mkdir(parents=True, exist_ok=True)
            sf.write(path, audio_patch(action, take), RATE, format='OGG', subtype='VORBIS')
            ids.append(f'echo_orb:{sound_id}')
        all_sounds[f'orb.{action}'] = {'subtitle': f'subtitles.echo_orb.orb.{action}', 'sounds': ids}
    json_asset('sounds.json', all_sounds)


if __name__ == '__main__':
    main()
