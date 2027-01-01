package com.abrar.motolog.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * A rider's paper: driving licence, RC, insurance, PUC and so on.
 *
 * The bike link uses ON DELETE SET NULL, not CASCADE. Bikes with any history are archived
 * (their documents stay linked); only an empty bike is hard-deleted, and then its papers
 * should not silently disappear with it. They stay in the list as "Not linked to a bike".
 *
 * Dates are LocalDate epoch days, so a date picked in the phone's zone never shifts.
 */
@Serializable
@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = BikeEntity::class,
            parentColumns = ["id"],
            childColumns = ["bikeId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("bikeId"), Index("expiryDateEpochDay")]
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** [com.abrar.motolog.shared.domain.model.DocumentType] name, e.g. "INSURANCE". */
    val type: String,

    /** Rider's own name for an "Other" document; blank otherwise. */
    @ColumnInfo(defaultValue = "")
    val customName: String = "",

    /** Bike this paper belongs to; null for the driving licence or an unlinked paper. */
    val bikeId: Long? = null,

    @ColumnInfo(defaultValue = "")
    val number: String = "",

    val issuedDateEpochDay: Long? = null,

    /** Null when the paper has no expiry (an RC is valid for about 15 years). */
    val expiryDateEpochDay: Long? = null,

    /** Insurer or other issuer. */
    @ColumnInfo(defaultValue = "")
    val provider: String = "",

    @ColumnInfo(defaultValue = "")
    val notes: String = "",

    /**
     * Attached photos / PDF as file names inside filesDir/documents/, one per line.
     * The files themselves are not part of the JSON backup.
     */
    @ColumnInfo(defaultValue = "")
    val attachmentPaths: String = "",

    /** Last reminder stage notified (DocumentExpiryCalculator.STAGE_*); reset when expiry changes. */
    @ColumnInfo(defaultValue = "0")
    val lastReminderStage: Int = 0,

    val createdAt: Long = System.currentTimeMillis(),

    val updatedAt: Long = System.currentTimeMillis()
) {
    val attachments: List<String>
        get() = attachmentPaths.lines().map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        fun joinAttachments(names: List<String>): String =
            names.map { it.trim() }.filter { it.isNotEmpty() && '\n' !in it }.joinToString("\n")
    }
}
