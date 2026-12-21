package app.novatube.data

/** Prüft, ob ein heruntergeladenes Update vollständig ist. */
object UpdateCheck {
    const val MIN_BYTES = 1_000_000L

    /**
     * [expected] ist die vom Server genannte Größe (kleiner oder gleich 0, wenn der Server keine nennt, z. B. bei
     * gepackter Übertragung). [written] ist, was tatsächlich ankam.
     */
    fun complete(expected: Long, written: Long, minBytes: Long = MIN_BYTES): Boolean =
        written >= minBytes && (expected <= 0L || expected == written)
}
