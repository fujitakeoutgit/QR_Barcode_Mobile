#!/usr/bin/env python3
"""Copies the chosen Kenney (kenney.nl, CC0) sounds into src/main/assets/kenney/.

The packs come from these public GitHub ports of Kenney's audio packs, each shipping
Kenney's CC0 1.0 license:
  https://github.com/Boyquotes/kenney-voiceover-fighter-for-godot
  https://github.com/Boyquotes/kenney-music-jingles-for-godot
  https://github.com/Boyquotes/kenney-digital-audio-for-godot
  https://github.com/Boyquotes/kenney-sci-fi-sounds-for-godot
  https://github.com/Boyquotes/kenney-impact-sounds-for-godot

Clone them side by side, then:
    python3 soundboard/tools/import_kenney.py /path/to/folder/with/the/clones

The file list must match KENNEY in data/DefaultSounds.kt.
"""
import os
import shutil
import sys

VOICE = "kenney-voiceover-fighter-for-godot/addons/kenney voiceover pack/voice type 1"
JINGLES = "kenney-music-jingles-for-godot/addons/kenney music jingles"
DIGITAL = "kenney-digital-audio-for-godot/addons/kenney digital audio"
SCIFI = "kenney-sci-fi-sounds-for-godot/addons/kenney sci-fi sounds"
IMPACT = "kenney-impact-sounds-for-godot/addons/kenney impact sounds"

# asset name -> source file
FILES = {}
for name in [
    "ready", "set", "go", "round", "final_round", "3", "2", "1", "game_over", "you_win", "you_lose",
    "its_a_tie", "congratulations", "new_highscore", "level_up", "power_up", "hurry_up", "time_over",
    "correct", "wrong", "mission_completed", "mission_failed", "objective_achieved",
    "war_fire_in_the_hole", "war_go_go_go", "war_look_out", "war_medic", "war_get_down",
    "war_cover_me", "war_reloading", "war_sniper", "war_target_destroyed",
]:
    FILES["voice_" + name.removeprefix("war_")] = f"{VOICE}/{name}.ogg"
for kind, folder, nums in [
    ("sax", "Sax jingles", [3, 7, 1, 12]),
    ("nes", "8-Bit jingles", [0, 13, 5, 12]),
    ("steel", "Steel jingles", [7, 1, 12, 13]),
    ("pizzi", "Pizzicato jingles", [7, 3, 1, 12]),
    ("hit", "Hit jingles", [15, 11, 3, 9]),
]:
    for i, n in enumerate(nums):
        FILES[f"jingle_{kind}_{i + 1}"] = (folder, f"jingles_{kind}_{n}.ogg")
for asset, src in {
    "laser_big": f"{SCIFI}/laser_large_000.ogg",
    "laser_retro": f"{SCIFI}/laser_retro_002.ogg",
    "blaster": f"{SCIFI}/laser_small_004.ogg",
    "laser_zap": f"{DIGITAL}/laser_1.ogg",
    "power_up_long": f"{DIGITAL}/power_up_1.ogg",
    "power_up_short": f"{DIGITAL}/power_up_12.ogg",
    "phaser_up": f"{DIGITAL}/phaser_up_1.ogg",
    "phaser_down": f"{DIGITAL}/phaser_down_3.ogg",
    "phase_jump": f"{DIGITAL}/phase_jump_1.ogg",
    "zap": f"{DIGITAL}/zap_1.ogg",
    "zap_up": f"{DIGITAL}/zap_three_tone_up.ogg",
    "zap_down": f"{DIGITAL}/zap_three_tone_down.ogg",
    "pep": f"{DIGITAL}/pep_sound_1.ogg",
    "space_trash": f"{DIGITAL}/space_trash_1.ogg",
    "explosion_crunch": f"{SCIFI}/explosion_crunch_004.ogg",
    "big_boom": f"{SCIFI}/low_frequency_explosion_000.ogg",
    "force_field": f"{SCIFI}/force_field_000.ogg",
    "door_open": f"{SCIFI}/door_open_000.ogg",
    "door_close": f"{SCIFI}/door_close_000.ogg",
    "slime": f"{SCIFI}/slime_000.ogg",
    "computer": f"{SCIFI}/computer_noise_000.ogg",
    "engine": f"{SCIFI}/space_engine_large_000.ogg",
    "punch": f"{IMPACT}/impact_punch_heavy_000.ogg",
    "smack": f"{IMPACT}/impact_punch_medium_000.ogg",
    "glass_smash": f"{IMPACT}/impact_glass_heavy_000.ogg",
    "bell": f"{IMPACT}/impact_bell_heavy_000.ogg",
    "metal_clang": f"{IMPACT}/impact_metal_heavy_000.ogg",
    "knock": f"{IMPACT}/impact_wood_heavy_000.ogg",
}.items():
    FILES[asset] = src


def find(root, src):
    if isinstance(src, str):
        return os.path.join(root, src)
    folder, name = src
    # The jingle folder names vary between pack versions; find the file by name.
    base = os.path.join(root, JINGLES)
    for dirpath, _, files in os.walk(base):
        if name in files:
            return os.path.join(dirpath, name)
    raise FileNotFoundError(f"{folder}/{name}")


def main():
    root = sys.argv[1]
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "assets", "kenney")
    os.makedirs(out, exist_ok=True)
    for asset, src in FILES.items():
        shutil.copyfile(find(root, src), os.path.join(out, asset + ".ogg"))
    with open(os.path.join(out, "LICENSE.txt"), "w") as f:
        f.write(
            "These sounds are by Kenney (www.kenney.nl), from the Voiceover Fighter, Music Jingles,\n"
            "Digital Audio, Sci-fi Sounds and Impact Sounds packs, licensed CC0 1.0 Universal\n"
            "(public domain): https://creativecommons.org/publicdomain/zero/1.0/\n"
        )
    print(f"copied {len(FILES)} sounds to {os.path.normpath(out)}")


if __name__ == "__main__":
    main()
