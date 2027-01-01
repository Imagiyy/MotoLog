package com.abrar.motolog.shared.domain.model

/**
 * Kinds of paper a rider keeps. Stored in the database by [name], so never rename an entry.
 *
 * [belongsToBike] is false only for the driving licence, which belongs to the rider.
 */
enum class DocumentType(
    val displayName: String,
    val shortName: String,
    val belongsToBike: Boolean
) {
    LICENCE("Driving licence", "Licence", belongsToBike = false),
    RC("Registration certificate (RC)", "RC", belongsToBike = true),
    INSURANCE("Insurance", "Insurance", belongsToBike = true),
    PUC("Pollution certificate (PUC)", "PUC", belongsToBike = true),
    FITNESS("Fitness certificate", "Fitness certificate", belongsToBike = true),
    PERMIT("Permit", "Permit", belongsToBike = true),
    OTHER("Other", "Other", belongsToBike = true);

    /** Name shown on lists and notifications; "Other" uses the rider's own name for it. */
    fun labelFor(customName: String?): String =
        if (this == OTHER) customName?.trim()?.takeIf { it.isNotEmpty() } ?: displayName else shortName

    companion object {
        /** Unknown names (e.g. from a newer backup) read as [OTHER] rather than failing. */
        fun fromName(name: String): DocumentType = entries.firstOrNull { it.name == name } ?: OTHER
    }
}
