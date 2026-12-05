package com.darkwisp.app.nostr

data class DmNotificationTarget(
    val peerPubkeyHex: String? = null,
    val groupConversationKey: String? = null
)

object DmNotificationTargetResolver {
    private val pubkeyPattern = Regex("^[0-9a-f]{64}$")

    fun resolve(rumor: Nip17.Rumor, myPubkeyHex: String): DmNotificationTarget? {
        val me = myPubkeyHex.lowercase()
        if (!pubkeyPattern.matches(me) || rumor.kind !in setOf(14, 15)) return null
        if (rumor.pubkey == me) return null
        if (rumor.tags.none { it.size >= 2 && it[0] == "p" && it[1] == me }) return null

        val participants = Nip17.getConversationParticipants(rumor, me)
        if (participants.isEmpty() || participants.any { !pubkeyPattern.matches(it) }) return null

        return if (participants.size == 1) {
            DmNotificationTarget(peerPubkeyHex = participants.single())
        } else {
            val key = (participants + me).distinct().sorted().joinToString(",")
            DmNotificationTarget(groupConversationKey = key)
        }
    }
}
