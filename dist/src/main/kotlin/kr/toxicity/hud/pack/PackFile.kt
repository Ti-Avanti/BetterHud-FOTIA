package kr.toxicity.hud.pack

class PackFile @JvmOverloads constructor(
    val path: String,
    val array: () -> ByteArray,
    val generatedFontPage: Boolean = false
) : () -> ByteArray by array
