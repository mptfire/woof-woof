package de.mptfire.woofwoof.core.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface AppSnapshotDao {
    @Query("SELECT * FROM app_snapshots ORDER BY label COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<AppSnapshotEntity>>

    @Query("SELECT * FROM app_snapshots")
    suspend fun getAllNow(): List<AppSnapshotEntity>

    @Query("SELECT * FROM app_snapshots WHERE packageName = :packageName")
    suspend fun getNow(packageName: String): AppSnapshotEntity?

    @Query("SELECT * FROM app_snapshots WHERE packageName = :packageName")
    fun observeOne(packageName: String): Flow<AppSnapshotEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AppSnapshotEntity>)

    @Query("DELETE FROM app_snapshots WHERE packageName IN (:removedPackages)")
    suspend fun deleteRemoved(removedPackages: List<String>)
}

@Dao
interface AppChangeDao {
    @Query("SELECT * FROM app_changes ORDER BY detectedAtMs DESC LIMIT 500")
    fun observeAll(): Flow<List<AppChangeEntity>>

    @Query("SELECT * FROM app_changes WHERE alertedAtMs IS NULL ORDER BY detectedAtMs ASC")
    suspend fun getPendingAlerts(): List<AppChangeEntity>

    @Query("SELECT COUNT(*) FROM app_changes")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM app_changes WHERE changeType != 'INSTALLED'")
    suspend fun countNonInstalled(): Int

    @Query("SELECT COUNT(DISTINCT detectedAtMs) FROM app_changes")
    suspend fun countDistinctTimestamps(): Int

    @Insert
    suspend fun insertAll(changes: List<AppChangeEntity>)

    @Query("UPDATE app_changes SET alertedAtMs = :nowMs WHERE id IN (:ids)")
    suspend fun markAlerted(ids: List<Long>, nowMs: Long)

    @Query("DELETE FROM app_changes WHERE detectedAtMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM app_changes")
    suspend fun clearAll()
}

@Dao
interface AppGroupDao {
    @Query("SELECT * FROM app_groups ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun observeGroups(): Flow<List<AppGroupEntity>>

    @Query("SELECT * FROM app_groups ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    suspend fun getAllGroupsNow(): List<AppGroupEntity>

    @Query("SELECT * FROM app_groups WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getGroupByName(name: String): AppGroupEntity?

    @Query("SELECT * FROM app_group_members")
    fun observeMembers(): Flow<List<AppGroupMemberEntity>>

    @Query("SELECT packageName FROM app_group_members")
    suspend fun getAssignedPackagesNow(): List<String>

    @Query("SELECT COUNT(*) FROM app_groups")
    suspend fun countGroups(): Int

    @Query("SELECT COUNT(*) FROM app_group_members")
    suspend fun countMembers(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGroup(group: AppGroupEntity): Long

    @Query("UPDATE app_groups SET name = :name WHERE id = :id")
    suspend fun renameGroup(id: Long, name: String)

    @Query("DELETE FROM app_groups WHERE id = :id")
    suspend fun deleteGroup(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun assignMember(member: AppGroupMemberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun assignMembers(members: List<AppGroupMemberEntity>)

    @Query("DELETE FROM app_group_members WHERE packageName = :packageName")
    suspend fun removeMember(packageName: String)
}

@Dao
interface PostureHistoryDao {
    @Query("SELECT * FROM posture_history WHERE scope = :scope ORDER BY recordedAtMs DESC LIMIT :limit")
    fun observeByScope(scope: String, limit: Int = 60): Flow<List<PostureHistoryEntity>>

    @Query("SELECT * FROM posture_history WHERE scope = :scope ORDER BY recordedAtMs DESC LIMIT 1")
    suspend fun getLatestByScope(scope: String): PostureHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: PostureHistoryEntity): Long

    @Update
    suspend fun update(entry: PostureHistoryEntity)

    @Query("DELETE FROM posture_history WHERE recordedAtMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long): Int
}

@Dao
interface RpcNonceDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun recordIfNew(entry: RpcNonceEntity): Long

    @Query("DELETE FROM rpc_nonces WHERE expiresAtMs < :nowMs")
    suspend fun pruneExpired(nowMs: Long): Int
}

private fun seedStarterGroups(db: SupportSQLiteDatabase) {
    db.execSQL("INSERT OR IGNORE INTO `app_groups` (`name`, `sortOrder`) VALUES ('Privacy', 1)")
    db.execSQL("INSERT OR IGNORE INTO `app_groups` (`name`, `sortOrder`) VALUES ('Finance', 2)")
    db.execSQL("INSERT OR IGNORE INTO `app_groups` (`name`, `sortOrder`) VALUES ('Work', 3)")
    db.execSQL("INSERT OR IGNORE INTO `app_groups` (`name`, `sortOrder`) VALUES ('Social', 4)")
    db.execSQL("INSERT OR IGNORE INTO `app_groups` (`name`, `sortOrder`) VALUES ('Tools', 5)")
}

val WOOF_DB_CREATE_CALLBACK = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        seedStarterGroups(db)
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `app_groups` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `sortOrder` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_app_groups_name` ON `app_groups` (`name`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `app_group_members` (
                `packageName` TEXT NOT NULL,
                `groupId` INTEGER NOT NULL,
                PRIMARY KEY(`packageName`),
                FOREIGN KEY(`groupId`) REFERENCES `app_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_app_group_members_groupId` ON `app_group_members` (`groupId`)"
        )
        seedStarterGroups(db)
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `posture_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `recordedAtMs` INTEGER NOT NULL,
                `scope` TEXT NOT NULL,
                `totalScore` INTEGER NOT NULL,
                `grade` TEXT NOT NULL,
                `hardening` INTEGER NOT NULL,
                `exposure` INTEGER NOT NULL,
                `privacy` INTEGER NOT NULL,
                `hygiene` INTEGER NOT NULL,
                `analyzedCount` INTEGER NOT NULL,
                `criticalCount` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_posture_history_recordedAtMs` ON `posture_history` (`recordedAtMs`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_posture_history_scope` ON `posture_history` (`scope`)"
        )
    }
}

@Database(
    entities = [
        AppSnapshotEntity::class,
        AppChangeEntity::class,
        RpcNonceEntity::class,
        AppGroupEntity::class,
        AppGroupMemberEntity::class,
        PostureHistoryEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class WoofDatabase : RoomDatabase() {
    abstract fun snapshotDao(): AppSnapshotDao
    abstract fun changeDao(): AppChangeDao
    abstract fun groupDao(): AppGroupDao
    abstract fun postureHistoryDao(): PostureHistoryDao
    abstract fun rpcNonceDao(): RpcNonceDao
}
