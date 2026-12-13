package com.soundboard.mobile.data

/** The built-in sounds (all synthesized by soundboard/tools/make_sounds.py) and their boards. */
object DefaultSounds {
    class Def(val file: String, val name: String, val emoji: String, val color: Int)
    class BoardDef(val key: String, val name: String, val emoji: String, val sounds: List<Def>)

    private fun c(i: Int) = PadColors[i]

    val boards: List<BoardDef> = listOf(
        BoardDef(
            "classics", "Classics", "🎭", listOf(
                Def("airhorn", "Air horn", "📯", c(0)),
                Def("rimshot", "Ba-dum-tss", "🥁", c(14)),
                Def("sad_trombone", "Sad trombone", "🎺", c(17)),
                Def("applause", "Applause", "👏", c(9)),
                Def("crickets", "Crickets", "🦗", c(10)),
                Def("tada", "Ta-da!", "🎉", c(13)),
                Def("buzzer", "Wrong", "❌", c(15)),
                Def("ding", "Correct", "✅", c(8)),
                Def("drumroll", "Drum roll", "🥁", c(4)),
                Def("dun_dun", "Dun dun dunnn", "😱", c(2)),
                Def("boing", "Boing", "🤸", c(12)),
                Def("slide_whistle", "Slide whistle", "📈", c(7)),
                Def("censor", "Bleep", "🤐", c(18)),
                Def("record_scratch", "Record scratch", "💿", c(3)),
                Def("whoosh", "Whoosh", "💨", c(6)),
                Def("explosion", "Explosion", "💥", c(15)),
                Def("doorbell", "Doorbell", "🔔", c(11)),
                Def("siren", "Siren", "🚨", c(0)),
                Def("alarm", "Alarm clock", "⏰", c(14)),
                Def("heartbeat", "Heartbeat", "💓", c(19)),
                Def("thunder", "Thunder", "⛈️", c(17)),
                Def("cha_ching", "Cha-ching", "💰", c(9)),
                Def("charge", "Charge!", "🏇", c(13)),
            )
        ),
        BoardDef(
            "game", "Game", "👾", listOf(
                Def("coin", "Coin", "🪙", c(13)),
                Def("power_up", "Power up", "⚡", c(5)),
                Def("jump", "Jump", "🦘", c(9)),
                Def("laser", "Laser", "🔫", c(0)),
                Def("level_up", "Level up", "⭐", c(12)),
                Def("extra_life", "Extra life", "💚", c(10)),
                Def("hurt", "Ouch", "💢", c(15)),
                Def("blip", "Blip", "🔘", c(6)),
                Def("teleport", "Teleport", "🌀", c(2)),
                Def("game_over", "Game over", "👾", c(18)),
            )
        ),
        BoardDef(
            "drums", "Drums", "🥁", listOf(
                Def("kick", "Kick", "🦶", c(0)),
                Def("snare", "Snare", "🥁", c(14)),
                Def("hihat", "Hi-hat", "🎩", c(12)),
                Def("open_hat", "Open hat", "🎩", c(11)),
                Def("clap", "Clap", "👏", c(1)),
                Def("rim", "Rim", "🪵", c(16)),
                Def("tom_hi", "High tom", "🔼", c(5)),
                Def("tom_lo", "Low tom", "🔽", c(4)),
                Def("crash", "Crash", "💥", c(13)),
                Def("cowbell", "Cowbell", "🐄", c(9)),
                Def("shaker", "Shaker", "🧂", c(7)),
                Def("bass_808", "808 bass", "🔊", c(2)),
            )
        ),
        BoardDef("mine", "My sounds", "🎙️", emptyList()),
    )

    fun assetRef(file: String) = "asset:sounds/$file.wav"
}
