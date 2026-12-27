package sh.haven.core.local.archive

/**
 * #959 Part B — the archive routing decision: which extractor handles a
 * file, from the sniffed format ([detectArchiveFormat]) plus the listing
 * facts ([listZipEntries] classifications, [list7zEntries] outcome), decided
 * before anything is written.
 *
 * Pure: no I/O. The caller maps [ArchiveRouteBlock] to a localized message
 * for the user.
 * Unrecognized formats never reach the router — a non-archive is not offered
 * an extraction route at all.
 */

/** Where an archive is extracted. */
enum class ArchiveRoute {
    /** The native reader handles it: plain or WinZip-AES zips, plain 7z. */
    NATIVE,

    /** It can't be handled; tell the user why via [ArchiveRouteBlock]. */
    NONE,
}

/** Why a file routes to [ArchiveRoute.NONE] — the caller maps it to a localized message. */
enum class ArchiveRouteBlock {
    /** Legacy ZipCrypto entries in a zip. */
    ZIP_CRYPTO,

    /** Header-encrypted 7z (`-mhe=on`). */
    SEVEN_ZIP_HEADER_ENCRYPTED,

    /** RAR (any version). */
    RAR,
}

/**
 * The routing decision for one archive. [blockedBy] is set only when
 * [route] is [ArchiveRoute.NONE].
 */
data class ArchiveRoutingDecision(
    val route: ArchiveRoute,
    val blockedBy: ArchiveRouteBlock? = null,
)

/**
 * Route an archive:
 * - ZIP: native, unless it carries ZipCrypto entries (encrypted on any method
 *   other than 99), which are refused outright — a partial native extraction
 *   would silently skip the encrypted entries.
 * - SEVEN_ZIP: native; a header-encrypted archive is refused.
 *   (7z has no content encryption — the header is the only encrypted part.)
 * - RAR: refused; unRAR is license-restricted.
 *
 * [zipHasZipCrypto] comes from [listZipEntries] (any entry classified
 * [ZipEntryClassification.ZIP_CRYPTO]); [sevenZipHeaderEncrypted] from
 * [list7zEntries] ([SevenZipListOutcome.HeaderEncrypted]).
 */
fun routeArchive(
    format: ArchiveFormat,
    zipHasZipCrypto: Boolean = false,
    sevenZipHeaderEncrypted: Boolean = false,
): ArchiveRoutingDecision = when (format) {
    ArchiveFormat.ZIP ->
        if (!zipHasZipCrypto) {
            ArchiveRoutingDecision(ArchiveRoute.NATIVE)
        } else {
            ArchiveRoutingDecision(ArchiveRoute.NONE, ArchiveRouteBlock.ZIP_CRYPTO)
        }
    ArchiveFormat.SEVEN_ZIP ->
        if (!sevenZipHeaderEncrypted) {
            ArchiveRoutingDecision(ArchiveRoute.NATIVE)
        } else {
            ArchiveRoutingDecision(ArchiveRoute.NONE, ArchiveRouteBlock.SEVEN_ZIP_HEADER_ENCRYPTED)
        }
    ArchiveFormat.RAR -> ArchiveRoutingDecision(ArchiveRoute.NONE, ArchiveRouteBlock.RAR)
}
