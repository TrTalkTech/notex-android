package app.notex.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

object NoteKinds {
    const val NOTE = "note"
    const val TASK = "task"
}

data class Note(
    val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val title: String,
    val body: String,
    val trashed: Boolean = false,
    val pinned: Boolean = false,
    val kind: String = NoteKinds.NOTE,
    val status: String = "",
    val due: String = "",
    val tags: String = "",
    val trashedAt: Long = 0L,
    val originKey: String = "",
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val title: String,
    val body: String,
    val trashed: Boolean,
    val pinned: Boolean = false,
    @ColumnInfo(defaultValue = "note") val kind: String = NoteKinds.NOTE,
    @ColumnInfo(defaultValue = "") val status: String = "",
    @ColumnInfo(defaultValue = "") val due: String = "",
    @ColumnInfo(defaultValue = "") val tags: String = "",
    @ColumnInfo(defaultValue = "0") val trashedAt: Long = 0L,
    @ColumnInfo(defaultValue = "") val originKey: String = "",
)

fun NoteEntity.toNote(): Note = Note(
    id, createdAt, updatedAt, title, body, trashed, pinned, kind, status, due, tags, trashedAt, originKey,
)

fun Note.showsInNoteList(): Boolean = !trashed && kind != NoteKinds.TASK

fun NoteEntity.showsInNoteList(): Boolean = !trashed && kind != NoteKinds.TASK

fun Note.isTask(): Boolean = kind == NoteKinds.TASK

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes")
    suspend fun allNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun findNote(id: String): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(items: List<NoteEntity>)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: String)
}

@Database(entities = [NoteEntity::class], version = 2, exportSchema = false)
abstract class NoteDatabase : RoomDatabase() {
    abstract fun dao(): NoteDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN kind TEXT NOT NULL DEFAULT 'note'")
                db.execSQL("ALTER TABLE notes ADD COLUMN status TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notes ADD COLUMN due TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notes ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notes ADD COLUMN trashedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notes ADD COLUMN originKey TEXT NOT NULL DEFAULT ''")
            }
        }

        fun create(context: Context): NoteDatabase =
            Room.databaseBuilder(context, NoteDatabase::class.java, "notex.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
