package app.appy.board

/** The last few copied texts, kept in memory only. */
class ClipboardHistory(private val limit: Int = 6) {
    private val list = ArrayList<String>()
    val items: List<String> get() = list

    /** Returns true if the list changed. */
    fun offer(text: CharSequence?, sensitive: Boolean, policy: FieldPolicy): Boolean {
        if (text.isNullOrBlank() || text.length > MAX_LENGTH) return false
        if (sensitive || !policy.mayRemember) return false
        val s = text.toString()
        list.remove(s)
        list.add(0, s)
        while (list.size > limit) list.removeAt(list.size - 1)
        return true
    }

    fun clear() = list.clear()

    private companion object { const val MAX_LENGTH = 20_000 }
}
