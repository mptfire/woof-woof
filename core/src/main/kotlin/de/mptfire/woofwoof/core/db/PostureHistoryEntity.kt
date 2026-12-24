package de.mptfire.woofwoof.core.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Daily/weekly historical posture snapshot stored locally in Room (v3).
 * Used to render the 8-week monospace posture trend inside Analysis.
 */
@Entity(
    tableName = "posture_history",
    indices = [Index("recordedAtMs"), Index("scope")],
)
data class PostureHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordedAtMs: Long,
    val scope: String, // "user" | "all"
    val totalScore: Int,
    val grade: String,
    val hardening: Int,
    val exposure: Int,
    val privacy: Int,
    val hygiene: Int,
    val analyzedCount: Int,
    val criticalCount: Int,
)
