package com.soundboard.mobile.data

/**
 * The built-in sounds and the groups they start in.
 *
 * - `sounds/…wav` are synthesized by soundboard/tools/make_sounds.py.
 * - `kenney/…ogg` are by Kenney (kenney.nl), CC0; copied by soundboard/tools/import_kenney.py.
 *
 * [Def.since] is the library version that added a sound: when the app updates, sounds newer than
 * the library are added once (sounds you deleted yourself don't come back).
 */
object DefaultSounds {
    /** Bump when adding built-in sounds, and give the new ones this `since`. */
    const val VERSION = 2

    class Def(
        val path: String,
        val name: String,
        val emoji: String,
        val color: Int,
        val since: Int = 1,
        val favorite: Boolean = false,
        val loop: Boolean = false,
    ) {
        val ref: String get() = "asset:$path"
    }

    class BoardDef(val name: String, val emoji: String, val sounds: List<Def>)

    private fun c(i: Int) = PadColors[i]
    private fun synth(file: String, name: String, emoji: String, color: Int, fav: Boolean = false) =
        Def("sounds/$file.wav", name, emoji, c(color), since = 1, favorite = fav)

    private fun k(file: String, name: String, emoji: String, color: Int, fav: Boolean = false, loop: Boolean = false) =
        Def("kenney/$file.ogg", name, emoji, c(color), since = 2, favorite = fav, loop = loop)

    val boards: List<BoardDef> = listOf(
        BoardDef(
            "Classics", "🎭", listOf(
                synth("airhorn", "Air horn", "📯", 0, fav = true),
                synth("rimshot", "Ba-dum-tss", "🥁", 14, fav = true),
                synth("sad_trombone", "Sad trombone", "🎺", 17, fav = true),
                synth("applause", "Applause", "👏", 9, fav = true),
                synth("crickets", "Crickets", "🦗", 10, fav = true),
                synth("tada", "Ta-da!", "🎉", 13),
                synth("buzzer", "Wrong", "❌", 15),
                synth("ding", "Correct", "✅", 8),
                synth("drumroll", "Drum roll", "🥁", 4, fav = true),
                synth("dun_dun", "Dun dun dunnn", "😱", 2),
                k("punch", "Punch", "👊", 15, fav = true),
                k("smack", "Smack", "🖐️", 1),
                k("glass_smash", "Glass smash", "🍾", 7),
                k("bell", "Bell", "🛎️", 12),
                k("metal_clang", "Clang", "🔩", 18),
                k("knock", "Knock", "🚪", 16),
                synth("boing", "Boing", "🤸", 12),
                synth("slide_whistle", "Slide whistle", "📈", 7),
                synth("censor", "Bleep", "🤐", 18),
                synth("record_scratch", "Record scratch", "💿", 3),
                synth("whoosh", "Whoosh", "💨", 6),
                synth("doorbell", "Doorbell", "🔔", 11),
                synth("siren", "Siren", "🚨", 0),
                synth("alarm", "Alarm clock", "⏰", 14),
                synth("heartbeat", "Heartbeat", "💓", 19),
                synth("thunder", "Thunder", "⛈️", 17),
                synth("cha_ching", "Cha-ching", "💰", 9),
                synth("charge", "Charge!", "🏇", 13),
            )
        ),
        BoardDef(
            "Announcer", "📢", listOf(
                k("voice_ready", "Ready?", "🙋", 5),
                k("voice_set", "Set", "✋", 6),
                k("voice_go", "Go!", "🏁", 9, fav = true),
                k("voice_3", "Three", "3️⃣", 3),
                k("voice_2", "Two", "2️⃣", 3),
                k("voice_1", "One", "1️⃣", 3),
                k("voice_round", "Round", "🔔", 4),
                k("voice_final_round", "Final round", "🥊", 0),
                k("voice_game_over", "Game over", "💀", 18, fav = true),
                k("voice_you_win", "You win!", "🏆", 13, fav = true),
                k("voice_you_lose", "You lose", "😵", 17),
                k("voice_its_a_tie", "It's a tie", "🤝", 7),
                k("voice_congratulations", "Congratulations", "🎊", 1),
                k("voice_new_highscore", "New high score", "🥇", 12),
                k("voice_level_up", "Level up", "⬆️", 10),
                k("voice_power_up", "Power up", "⚡", 13),
                k("voice_hurry_up", "Hurry up!", "⏱️", 14),
                k("voice_time_over", "Time over", "⌛", 16),
                k("voice_correct", "Correct", "✅", 8),
                k("voice_wrong", "Wrong", "❌", 15),
                k("voice_mission_completed", "Mission completed", "🎖️", 9),
                k("voice_mission_failed", "Mission failed", "📉", 18),
                k("voice_objective_achieved", "Objective achieved", "🎯", 5),
                k("voice_fire_in_the_hole", "Fire in the hole!", "🧨", 0, fav = true),
                k("voice_go_go_go", "Go go go!", "🏃", 9),
                k("voice_look_out", "Look out!", "👀", 14),
                k("voice_medic", "Medic!", "🚑", 0),
                k("voice_get_down", "Get down!", "🙇", 16),
                k("voice_cover_me", "Cover me!", "🛡️", 4),
                k("voice_reloading", "Reloading!", "🔄", 17),
                k("voice_sniper", "Sniper!", "🎯", 18),
                k("voice_target_destroyed", "Target destroyed", "💥", 15),
            )
        ),
        BoardDef(
            "Game", "👾", listOf(
                k("laser_big", "Laser", "🔫", 0, fav = true),
                k("laser_retro", "Pew", "👾", 3),
                k("blaster", "Blaster", "🔥", 15),
                k("laser_zap", "Laser zap", "⚡", 5),
                k("power_up_long", "Power up", "🍄", 13),
                k("power_up_short", "Bonus", "⭐", 12),
                k("phaser_up", "Phaser up", "📈", 9),
                k("phaser_down", "Phaser down", "📉", 17),
                k("phase_jump", "Jump", "🦘", 10),
                k("zap", "Zap", "🌩️", 6),
                k("zap_up", "Zap up", "🔼", 7),
                k("zap_down", "Zap down", "🔽", 4),
                k("pep", "Blip", "🔘", 8),
                k("space_trash", "Space junk", "🛰️", 18),
                k("explosion_crunch", "Explosion", "💥", 14, fav = true),
                k("big_boom", "Big boom", "☢️", 16),
                k("force_field", "Force field", "🛡️", 2),
                k("door_open", "Door open", "🚪", 11),
                k("door_close", "Door close", "🚪", 16),
                k("slime", "Slime", "🟢", 10),
                k("computer", "Computer", "🖥️", 6, loop = true),
                k("engine", "Engine hum", "🚀", 19, loop = true),
            )
        ),
        BoardDef(
            "Jingles", "🎶", listOf(
                k("jingle_sax_1", "Sax 1", "🎷", 1),
                k("jingle_sax_2", "Sax 2", "🎷", 1, fav = true),
                k("jingle_sax_3", "Sax 3", "🎷", 1),
                k("jingle_sax_4", "Sax 4", "🎷", 1),
                k("jingle_nes_1", "8-bit 1", "👾", 5),
                k("jingle_nes_2", "8-bit 2", "👾", 5),
                k("jingle_nes_3", "8-bit 3", "👾", 5),
                k("jingle_nes_4", "8-bit 4", "👾", 5),
                k("jingle_steel_1", "Steel drum 1", "🏝️", 7),
                k("jingle_steel_2", "Steel drum 2", "🏝️", 7),
                k("jingle_steel_3", "Steel drum 3", "🏝️", 7),
                k("jingle_steel_4", "Steel drum 4", "🏝️", 7),
                k("jingle_pizzi_1", "Strings 1", "🎻", 16),
                k("jingle_pizzi_2", "Strings 2", "🎻", 16),
                k("jingle_pizzi_3", "Strings 3", "🎻", 16),
                k("jingle_pizzi_4", "Strings 4", "🎻", 16),
                k("jingle_hit_1", "Stinger 1", "🎺", 13),
                k("jingle_hit_2", "Stinger 2", "🎺", 13),
                k("jingle_hit_3", "Stinger 3", "🎺", 13),
                k("jingle_hit_4", "Stinger 4", "🎺", 13),
            )
        ),
        BoardDef(
            "Drums", "🥁", listOf(
                synth("kick", "Kick", "🦶", 0),
                synth("snare", "Snare", "🥁", 14),
                synth("hihat", "Hi-hat", "🎩", 12),
                synth("open_hat", "Open hat", "🎩", 11),
                synth("clap", "Clap", "👏", 1),
                synth("rim", "Rim", "🪵", 16),
                synth("tom_hi", "High tom", "🔼", 5),
                synth("tom_lo", "Low tom", "🔽", 4),
                synth("crash", "Crash", "💥", 13),
                synth("cowbell", "Cowbell", "🐄", 9),
                synth("shaker", "Shaker", "🧂", 7),
                synth("bass_808", "808 bass", "🔊", 2),
            )
        ),
        BoardDef("My sounds", "🎙️", emptyList()),
    )

    val all: List<Def> get() = boards.flatMap { it.sounds }
}
