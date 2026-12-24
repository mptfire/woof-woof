package de.mptfire.woofwoof.core.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "app_groups",
    indices = [Index(value = ["name"], unique = true)],
)
data class AppGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "app_group_members",
    foreignKeys = [
        ForeignKey(
            entity = AppGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["groupId"])],
)
data class AppGroupMemberEntity(
    @PrimaryKey val packageName: String,
    val groupId: Long,
)
