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

    /**
     * v5 adds the offline-first gamification cache: challenge progress, squad
     * goals, battles, and weekly ranking snapshots. The new tables are created
     * with composite indexes on squad and time columns so Room reads stay cheap.
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE challenges ADD COLUMN created_by TEXT NOT NULL DEFAULT ''",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS challenge_progress (" +
                    "challenge_id TEXT NOT NULL, " +
                    "user_id TEXT NOT NULL, " +
                    "display_name TEXT NOT NULL DEFAULT '', " +
                    "progress_value REAL NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY (challenge_id, user_id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_challenge_progress_challenge_id " +
                    "ON challenge_progress (challenge_id)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS group_goals (" +
                    "id TEXT PRIMARY KEY NOT NULL, " +
                    "squad_id TEXT NOT NULL, " +
                    "title TEXT NOT NULL, " +
                    "metric_type TEXT NOT NULL, " +
                    "target_value INTEGER NOT NULL, " +
                    "starts_at INTEGER NOT NULL, " +
                    "ends_at INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "created_by TEXT NOT NULL DEFAULT '')",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_group_goals_squad_id_ends_at " +
                    "ON group_goals (squad_id, ends_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_group_goals_squad_id_created_at " +
                    "ON group_goals (squad_id, created_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS group_goal_progress (" +
                    "goal_id TEXT PRIMARY KEY NOT NULL, " +
                    "progress_value REAL NOT NULL, " +
                    "updated_at INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS battles (" +
                    "id TEXT PRIMARY KEY NOT NULL, " +
                    "squad_id TEXT NOT NULL, " +
                    "challenger_id TEXT NOT NULL, " +
                    "opponent_id TEXT NOT NULL, " +
                    "metric_type TEXT NOT NULL, " +
                    "target_value INTEGER NOT NULL, " +
                    "starts_at INTEGER NOT NULL, " +
                    "ends_at INTEGER NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "winner_id TEXT, " +
                    "challenger_progress REAL NOT NULL DEFAULT 0, " +
                    "opponent_progress REAL NOT NULL DEFAULT 0, " +
                    "created_at INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_battles_squad_id_ends_at " +
                    "ON battles (squad_id, ends_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_battles_squad_id_created_at " +
                    "ON battles (squad_id, created_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS weekly_rankings (" +
                    "squad_id TEXT NOT NULL, " +
                    "week_key TEXT NOT NULL, " +
                    "user_id TEXT NOT NULL, " +
                    "display_name TEXT NOT NULL, " +
                    "volume_kg REAL NOT NULL, " +
                    "sessions INTEGER NOT NULL, " +
                    "rank INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY (squad_id, week_key, user_id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_weekly_rankings_squad_id_week_key_rank " +
                    "ON weekly_rankings (squad_id, week_key, rank)",
            )
        }
    }
}
