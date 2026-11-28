package app.hypertrophy.core.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Room migrations for the offline-first schema. */
object Migrations {
    /**
     * v4 adds an explicit, durable session duration. Existing rows keep the
     * wall-clock span so old history remains readable without a data rewrite.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE workout_sessions " +
                    "ADD COLUMN duration_seconds INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "UPDATE workout_sessions SET duration_seconds = " +
                    "MAX(0, (ended_at - started_at) / 1000)",
            )
        }
    }
}
