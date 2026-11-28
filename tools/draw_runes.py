#!/usr/bin/env python3
"""Draw the checked-in 16x16 rune textures and a nearest-neighbor atlas.

Run from any directory: python tools/draw_runes.py (requires Pillow).
Use --check to verify all existing PNG pixels without rewriting any files.
Pass specific rune IDs to draw or check only those textures (without an atlas).
The glyphs below are individually drawn in 9x9, not font characters.
"""

from __future__ import annotations

import argparse
import re
from collections import Counter
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/echobounce/rune"
TEXTURES = ROOT / "src/main/resources/assets/echo_orb/textures/item"
PREVIEW = ROOT / "build/rune-atlas.png"

# Pairs are x,y from 0 to 8; spaces start a new pen stroke. Isolated pairs
# are peck marks. All coordinates are at final pixel size.
GLYPHS = {
    # Main: action, elemental, and implement marks.
    "shockwave": "0787 0661 2642 4580 67",
    "singularity_pull": "846280 80605232 32244565 655557 44 02",
    "time_slow": "1171 1777 211324443567 615364443567 333403 7476",
    "grapple_pull": "1717355261 615274848271 4676 17",
    "void_platform": "1230321252 034383 064686 244467",
    "owner_homing": "07357574736251 516002 5142 7384 16",
    "blink_teleport": "32141638 5636745838 736562634676 50",
    "swap_position": "133373 535173 5375 1575 1533 1537",
    "speed_surge": "215427 518457 0323 0525",
    "precision_mine": "16305273 325257 11415154 0484",
    "sponge_absorb": "22426274564826441322 33 54 86 67 07",
    "obsidian_condense": "41057238581441 4144 4467 4427 44",
    "excavate_3x3": "112131 415161 617181 141516 343536 545556 171838 475878 77",
    "glimmer_beacon": "434163 274767 364656 543252 314052 15 75",
    "redstone_pulse": "05353550664775 13 77",
    "redstone_entity_counter": "224264 214226 46262652 17475777 76",
    "redstone_signal_sampler": "133333555575 166676 2161 41 54",
    "mechanical_toggle": "274767 4654443262 4161 6535 16",
    "echo_radar": "1713447276 2725456567 374757 4462 47",
    "vitality_pulse": "234123 634163 235863 4316447476 07",
    "area_harvest": "17676776 426243 433626133431 434627 52",
    "healing_wave": "4246 2464 17263747576877 3638 5658",
    # Support: bindrunes, paired cuts, directional marks, and guards.
    "power_amp": "4741 411363 2535455565 323657 526647",
    "area_expand": "33131331 53737371 35151737 55757757 44",
    "duration_extend": "1272 1464 1676 214366 51 57",
    "support_relay": "1230123442 4260526482 44 46 47",
    "support_use_limit": "22727276262622 244474 334245 364656",
    "support_insulator": "2140626346573746252321 3236 5256 254565",
    "support_dir_up": "4741 144174 2555 26 56",
    "support_dir_down": "4147 144774 2353 22 52",
    "support_dir_left": "7414 411447 5256 62 66",
    "support_dir_right": "1474 417447 3236 22 26",
    "support_overload_core": "41242547656441 4408 4480 4400 4488 43",
    "double_cast": "214363 244666 2628 6668",
    "triple_cast": "224060 244262 264464 47",
    "quad_cast": "214361 254765 122434 725464 44",
    "split_two": "4744 442120 446160 1737 5777",
    "split_three": "474341 431120 436180 13 73 46",
    "star_burst": "4147 1474 2256 6226 40 48 05 85",
    "cluster_bomb": "4123446541 3336372433 5356576453 44 17 77",
    "child_track_mother": "2141626346252321 26173626 56277656 44",
    "magnet_pickup": "21323345655651 2220 5250 36 47 57",
    "silk_touch": "16144161562716 254351 263656 47 52",
    "fortune_amp": "4133455341 1547577415 4417 4477 41",
    "terrain_protect": "124172755847171512 2614345366 37",
    "ally_exempt": "224364655746372522 3222243242443232 4655544648",
    # Modifiers: trajectory diagrams, stone-bound mechanisms, and recall marks.
    "speed_boost": "125274 165674 233343 274757 62 34",
    "air_brake": "2464 234354 253545 725674 272737 31",
    "mod_elasticity_up": "17253645376377 611383 63 06",
    "mod_elasticity_down": "14253645366374 472666 44 07 77",
    "mod_gravity_up": "4146 241464 3738465867 13 73",
    "mod_gravity_down": "4147 472565 31306061 16 76",
    "mod_bounces_up": "072537465775 1363 2331 5262 52",
    "mod_bounces_down": "072537465775 1333 5333 24 64",
    "precision_focus": "111333 713353 173535 776555 4058 44",
    "mod_scatter": "11224363 17446377 4447 7263 61 06",
    "mod_hitbox_up": "22406265472622 2200 6280 2608 6588 44",
    "mod_hitbox_down": "111777717111 2233 6253 2635 6655 44",
    "ground_hug": "1325426474 2474 074787 4657",
    "brief_hover": "162638476775 524164 1623 7563 44 18 78",
    "homing": "201226475767756252 534264 47 03",
    "mod_child_split": "1644547674 4441 413252 3363 17 77",
    "mod_impact_lock": "225262656637271522 254565 4050 4446",
    "mod_fluid_bounce": "17263747576877 084888 36443323 443575 61",
    "mod_fluid_pass": "17263747576877 4247 472666 214171",
    "mod_pierce": "4373 734171 07256381 1828 31",
    "phase_through": "1737221417 5755757757 254565 644464 41",
    "mod_recovery_drop": "4146 462464 1737475777 28 68",
    "mod_recovery_destroy": "224264 62544566 264237 4748 18 76",
    "mod_recovery_return": "653527232263 632747 634163 14",
    "mod_recovery_teleport": "17371517 51715351 244455 453477 36 66",
    "mod_recovery_tether": "214063663746253221 223444654647 4446 465767675647",
    "mod_orb_immune": "244172755847171524 324354553632 6345",
    "mod_backpack_storage": "22727277272722 2474 4345 3335 5355",
    "mod_ore_filter": "1252725548474716271212 2333435363 2444 65 47",
    # Echo: engraved event seals, tally marks, and liturgical initials.
    "trigger_on_hit": "114477 4174 144548 224262 37 67",
    "trigger_timer": "214162654736252321 424454 4121 47",
    "material_sensor": "124171 124771 2432465424 44 37 57",
    "trigger_deathrattle": "234164664757372623 3648 5648 33 53 44",
    "echo_counter": "214747 4147 6167 1772 13 75",
    "echo_threshold": "1737475777 1452 3545 5472 51 76",
    "echo_low_speed": "1474 4163 4147 474666 175777",
    "echo_cond_skip": "1742341777 244254 534157 07",
    "meta_echo_repeat": "135271746656 567686 63342625243545 432545",
    "meta_alpha": "164176 2646 36 5256 44",
    "meta_omega": "17273723214162655777 275777 44",
    # Legacy category marks, retained for resource-pack compatibility.
    "active": "4741 4163746354 45363747 14",
    "modifier": "134164744767 675464 323747 44",
    "trigger": "124171755847171512 4345 33 53 47",
    "multicast": "214263 244566 274868 47",
    # Plain stock: shallow tool marks, no imbued sign.
    "blank": "2331 3360 1554 5748 26",
}

# Opaque alpha silhouettes encode role even with the colors removed.
# Main: spearhead seal. Support: key-notched cross. Modifier: cut lozenge.
# Echo: hypogeum arch and split plinth. Blank: chipped raw tablet.
ROLE_OUTLINES = {
    "MAIN": [(6, 1), (9, 1), (9, 2), (11, 2), (11, 3), (13, 4),
             (14, 6), (14, 10), (12, 12), (10, 13), (9, 14), (6, 14),
             (5, 13), (3, 12), (1, 10), (1, 6), (2, 4), (4, 3), (4, 2), (6, 2)],
    "SUPPORT": [(4, 1), (11, 1), (11, 3), (13, 3), (13, 4), (14, 4),
                (14, 11), (11, 11), (11, 13), (10, 14), (5, 14), (4, 13),
                (4, 11), (1, 11), (1, 4), (2, 4), (2, 3), (4, 3)],
    "MODIFIER": [(5, 1), (11, 1), (11, 2), (13, 3), (14, 5), (14, 9),
                 (13, 11), (10, 14), (4, 14), (4, 13), (2, 12), (1, 10),
                 (1, 6), (2, 4)],
    "ECHO": [(6, 1), (9, 1), (11, 2), (13, 4), (14, 6), (14, 12),
             (13, 12), (13, 14), (10, 14), (9, 13), (6, 13), (5, 14),
             (2, 14), (2, 12), (1, 12), (1, 6), (2, 4), (4, 2)],
    "BLANK": [(4, 1), (9, 1), (9, 2), (12, 2), (13, 4), (13, 6), (14, 6),
              (14, 11), (12, 13), (10, 13), (10, 14), (3, 14), (3, 13),
              (1, 11), (2, 10), (1, 8), (1, 5), (3, 3), (3, 2)],
}

ROLE_METAL = {
    "MAIN": ("536e89", "a8d0d8", "6a9cbb", "202c46"),
    "SUPPORT": ("80624e", "edc991", "b38a57", "352840"),
    "MODIFIER": ("4b746b", "a5c4a6", "679987", "1c3540"),
    "ECHO": ("6d5d90", "c4afe4", "8f75b5", "302747"),
    "BLANK": ("616e85", "99a5b6", "788599", "353c50"),
}

# Hot core to cool shadow: the existing school hues tempered by their own
# mineral colors. Color is strongest in the incision and the rim's two pins.
SCHOOL_ENAMEL = {
    "IMPACT": ("ccffff", "47e3ee", "22819d", "152f4d"),
    "MOTION": ("d8edff", "7eb5ff", "496cae", "192b50"),
    "TERRAIN": ("bcfae7", "47c9b6", "278875", "143f43"),
    "DEVICE": ("e3e4ff", "a19bfa", "6553b4", "28264f"),
    "LIFE": ("c5ffd2", "63d98c", "31875d", "173b36"),
    "AMPLIFY": ("fff1c4", "f0b95d", "97613a", "45302c"),
    "MULTICAST": ("ffe6c6", "f7a368", "af603e", "472a30"),
    "SPLIT": ("fcf7b2", "e7cf67", "978042", "3f352e"),
    "HARVEST": ("edf8c1", "b6d96f", "698638", "303d32"),
    "WARD": ("ffe0d5", "ef9b90", "a45461", "462b3c"),
    "KINETIC": ("d4ffdf", "80e5a0", "42856b", "1d403e"),
    "PHASE": ("e6efff", "9eaed0", "606d97", "2d354b"),
    "RECOVERY": ("ffe4f3", "f2a1d0", "a9639b", "462641"),
    "TRIGGER": ("efe1ff", "c59afa", "8961b2", "35254c"),
    "META": ("ffdefe", "e898ed", "a05cad", "412444"),
    "BLANK": ("758398", "788599", "66728a", "434c63"),
}

LEGACY = {
    "active": ("MAIN", "IMPACT"),
    "modifier": ("MODIFIER", "KINETIC"),
    "trigger": ("ECHO", "TRIGGER"),
    "multicast": ("SUPPORT", "MULTICAST"),
    "blank": ("BLANK", "BLANK"),
}


def registry() -> dict[str, tuple[str, str]]:
    """Read explicit definitions and the four generated directional IDs."""
    source = (JAVA / "RuneRegistry.java").read_text(encoding="utf-8")
    # Preserve source order to keep the preview grouped in registry order.
    result = {}
    pattern = (r'(?:\b(?:stackable|unique|exclusive)\("(\w+)",\s*'
               r'RuneCategory\.(\w+),\s*RuneSubcategory\.(\w+),)'
               r'|(?:for \(String direction : List\.of\(([^)]*)\)\) \{\s*'
               r'stackable\("support_dir_" \+ direction,\s*RuneCategory\.(\w+),\s*RuneSubcategory\.(\w+),)')
    for id_, role, school, directions, dir_role, dir_school in re.findall(pattern, source):
        if id_:
            result[id_] = (role, school)
        else:
            for direction in re.findall(r'"(\w+)"', directions):
                result[f"support_dir_{direction}"] = (dir_role, dir_school)
    return result


def rgb(code: str) -> tuple[int, int, int]:
    return tuple(bytes.fromhex(code))


def mix(a, b, amount):
    return tuple(round(x * (1 - amount) + y * amount) for x, y in zip(a, b))


def points(mask: Image.Image) -> set[tuple[int, int]]:
    return {(x, y) for x in range(mask.width) for y in range(mask.height)
            if mask.getpixel((x, y))}


def glyph_mask(id_: str) -> Image.Image:
    glyph = Image.new("1", (16, 16))
    draw = ImageDraw.Draw(glyph)
    for stroke in GLYPHS[id_].split():
        assert len(stroke) % 2 == 0 and all(n in "012345678" for n in stroke), (id_, stroke)
        nodes = [(int(x) + 3, int(y) + 3) for x, y in zip(stroke[::2], stroke[1::2])]
        (draw.point if len(nodes) == 1 else draw.line)(nodes, fill=1)
    return glyph


def draw_rune(id_: str, role: str, school: str) -> Image.Image:
    mask = Image.new("1", (16, 16))
    ImageDraw.Draw(mask).polygon(ROLE_OUTLINES[role], fill=1)
    stone = points(mask)
    metallic, pale, bevel, core = map(rgb, ROLE_METAL[role])
    hot, vivid, low, recess = map(rgb, SCHOOL_ENAMEL[school])
    outline = (18, 18, 29)
    result = Image.new("RGBA", mask.size)

    def px(pos, color):
        if pos in stone:
            result.putpixel(pos, (*color, 255))

    # Cut silhouette and bevel; leave clean console-sized alpha padding.
    body = set()
    for x, y in stone:
        n, w, s, e = [(x, y - 1), (x - 1, y), (x, y + 1), (x + 1, y)]
        if any(p not in stone for p in (n, w, s, e)):
            px((x, y), mix(outline, recess, .35) if n not in stone or w not in stone else outline)
        elif (x - 1, y - 1) not in stone or (x, y - 2) not in stone:
            px((x, y), pale if (x + 2 * y) % 5 < 2 else bevel)
        elif (x + 1, y + 1) not in stone or (x, y + 2) not in stone:
            px((x, y), mix(metallic, outline, .45))
        elif (x - 2, y) not in stone or (x + 2, y) not in stone:
            px((x, y), metallic if x < 8 else mix(metallic, outline, .32))
        else:
            body.add((x, y))
            value = ((x * 17 + y * 13 + (x * y * 3)) % 17)
            faceted = mix(core, recess, .43)
            lift = .10 + (.13 if x + y < 12 else 0) + (.10 if value in (2, 6, 9) else 0)
            px((x, y), mix(faceted, metallic, lift if role != "BLANK" else lift + .16))

    # Corner pecks in the metal: the recurring touchstone on each role.
    marks = {
        "MAIN": ((7, 2), (8, 2), (2, 8), (13, 8), (7, 13), (8, 13)),
        "SUPPORT": ((5, 2), (10, 2), (2, 6), (13, 6), (5, 12), (10, 12)),
        "MODIFIER": ((6, 2), (10, 2), (2, 9), (13, 6), (5, 13), (9, 13)),
        "ECHO": ((6, 2), (9, 2), (2, 10), (13, 10), (3, 13), (12, 13)),
        "BLANK": ((4, 2), (11, 3), (2, 7), (13, 9), (5, 13), (7, 13)),
    }
    for index, position in enumerate(marks[role]):
        px(position, (vivid if index in (0, 3) else low) if role != "BLANK" else (bevel if index % 2 == 0 else core))

    cut = points(glyph_mask(id_))
    assert cut <= stone, (id_, cut - stone)
    for x, y in sorted(cut):
        # Displaced graphite shadow and a much subtler glint on the lower lip.
        for p in ((x + 1, y), (x, y + 1)):
            if p not in cut and p in body:
                px(p, mix(outline, recess, .4))
        lip = (x, y - 1)
        if lip not in cut and lip in body:
            px(lip, mix(core, bevel, .28))
    for x, y in cut:
        lit = ((x, y - 1) not in cut and ((x + 2 * y) % 5 in (0, 1) or x + y < 12))
        px((x, y), hot if lit else (vivid if y < 11 or x < 7 else mix(vivid, low, .36)))
    return result


def texture_path(id_: str) -> Path:
    return TEXTURES / ("blank_rune.png" if id_ == "blank" else f"rune_{id_}.png")


def write_preview(groups, sprites):
    scale, cols, cw, ch = 3, 7, 134, 74
    rows = [(role, [id_ for id_, (r, _) in groups.items() if r == role]) for role in ROLE_OUTLINES]
    rows = [item for item in rows if item[1]]
    height = 84 + sum(39 + ((len(ids) + cols - 1) // cols) * ch for _, ids in rows)
    atlas = Image.new("RGBA", (36 + cols * cw, height), (22, 25, 37, 255))
    draw = ImageDraw.Draw(atlas)
    title = ImageFont.load_default(size=26)
    section = ImageFont.load_default(size=15)
    label = ImageFont.load_default(size=11)
    draw.text((18, 16), "ECHO ORB / ENGRAVED RUNE ATLAS", font=title, fill="#e4e9f4")
    draw.text((18, 50), f"{len(sprites)} hand-cut signs  |  role-shaped stone, school-colored inlay  |  16 px source, 3x view", font=section, fill="#a3acc7")
    y = 83
    for role, ids in rows:
        accent = "#" + ROLE_METAL[role][1]
        draw.line((18, y, atlas.width - 18, y), fill="#393c52")
        draw.text((18, y + 7), f"{role}  /  {len(ids):02d}", fill=accent, font=section)
        y += 30
        for i, id_ in enumerate(ids):
            ty, x = y + (i // cols) * ch, 18 + (i % cols) * cw
            tile = sprites[id_]
            draw.rounded_rectangle((x, ty, x + cw - 6, ty + ch - 5), radius=4, fill="#292d40", outline="#353850")
            atlas.alpha_composite(tile.resize((16 * scale, 16 * scale), resample=Image.Resampling.NEAREST), (x + 40, ty + 1))
            name = id_.removeprefix("mod_").removeprefix("support_").replace("_", " ")
            if id_ in LEGACY and id_ != "blank":
                name = "legacy " + name
            school = groups[id_][1]
            draw.text((x + 63, ty + 50), name, anchor="mt", font=label, fill="#" + SCHOOL_ENAMEL[school][1])
        y += 9 + ((len(ids) + cols - 1) // cols) * ch
    PREVIEW.parent.mkdir(exist_ok=True)
    atlas.convert("RGB").save(PREVIEW, optimize=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("ids", nargs="*", metavar="RUNE_ID")
    args = parser.parse_args()
    actual_registry = registry()
    assert actual_registry and len(actual_registry) > 50, "Registry could not be parsed"
    groups = actual_registry | LEGACY
    requested = set(args.ids)
    if unknown := requested - groups.keys():
        parser.error(f"Unknown rune IDs: {', '.join(sorted(unknown))}")
    assert groups.keys() == GLYPHS.keys(), (
        f"Missing glyphs: {groups.keys() - GLYPHS.keys()}; obsolete glyphs: {GLYPHS.keys() - groups.keys()}"
    )
    masks = {glyph_mask(id_).tobytes() for id_ in groups}
    assert len(masks) == len(groups), "Duplicate glyph silhouettes"
    sprites = {id_: draw_rune(id_, *groups[id_]) for id_ in groups}
    assert len({tile.tobytes() for tile in sprites.values()}) == len(sprites), "Duplicate sprites"
    assert all(tile.getbbox()[0] > 0 and tile.getbbox()[1] > 0 and tile.getbbox()[2] < 16 and tile.getbbox()[3] < 16
               for tile in sprites.values()), "Missing transparent pixel around the silhouette"
    known = {texture_path(id_) for id_ in groups}
    on_disk = set(TEXTURES.glob("rune_*.png")) | {TEXTURES / "blank_rune.png"}
    assert not on_disk - known, f"Unaccounted rune PNGs: {on_disk - known}"
    for id_, tile in sprites.items():
        if requested and id_ not in requested:
            continue
        path = texture_path(id_)
        if args.check:
            with Image.open(path) as actual:
                assert actual.mode == "RGBA" and actual.size == tile.size and actual.tobytes() == tile.tobytes(), path
        else:
            tile.save(path, optimize=True)
    action = 'Verified' if args.check else 'Drew'
    if requested:
        print(f"{action} {len(requested)} selected 16x16 RGBA textures: {', '.join(sorted(requested))}.")
        return
    if not args.check:
        write_preview(groups, sprites)
    print(f"{action} {len(sprites)} distinct 16x16 RGBA textures: "
          f"{len(actual_registry)} registry runes, 4 legacy runes, 1 blank.")
    print("Roles:", dict(Counter(role for role, _ in groups.values())))
    print("Schools:", dict(Counter(school for _, school in groups.values())))


if __name__ == "__main__":
    main()
