package sh.haven.core.session

/**
 * One transport's contribution to the cross-transport operations in
 * [SessionManagerRegistry].
 *
 * Transports contribute themselves with `@IntoSet` against this lightweight
 * `:core:session` contract so neither the registry nor individual transport
 * modules need a compile dependency on `:core:ssh`.
 */
interface TransportSessionManager {

    /** Identifies this transport in the unified [Session] view. */
    val transport: Transport

    /** Disconnect every session this transport holds for [profileId]. */
    fun removeAllSessionsForProfile(profileId: String)

    /**
     * Every session this transport knows about as a unified [Session],
     * including inactive ones (DISCONNECTED, ERROR), so consumers can present
     * a full registered-session list rather than only live ones.
     */
    val sessions: List<Session> get() = emptyList()

    /** How many sessions are CONNECTED / CONNECTING / RECONNECTING. */
    val activeSessionCount: Int get() = 0
}
