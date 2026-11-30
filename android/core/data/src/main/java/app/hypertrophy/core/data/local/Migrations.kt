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

    /**
     * v6 adds the offline-first social cache. Chat and host state survive
     * process death; activity and invitation rows let the squad screen render
     * entirely from Room while the outbox drains privacy and response writes.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS squad_messages (" +
                    "id TEXT NOT NULL, " +
                    "squad_id TEXT NOT NULL, " +
                    "user_id TEXT NOT NULL, " +
                    "body TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "is_system INTEGER NOT NULL, " +
                    "PRIMARY KEY (id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_squad_messages_squad_id_created_at " +
                    "ON squad_messages (squad_id, created_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_squad_messages_user_id_created_at " +
                    "ON squad_messages (user_id, created_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS squad_presence (" +
                    "squad_id TEXT NOT NULL, " +
                    "user_id TEXT NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "detail TEXT NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY (squad_id, user_id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_squad_presence_squad_id_updated_at " +
                    "ON squad_presence (squad_id, updated_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS squad_activities (" +
                    "id TEXT NOT NULL, " +
                    "squad_id TEXT NOT NULL, " +
                    "user_id TEXT NOT NULL, " +
                    "type TEXT NOT NULL, " +
                    "title TEXT NOT NULL, " +
                    "body TEXT NOT NULL, " +
                    "payload_json TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "is_read INTEGER NOT NULL, " +
                    "PRIMARY KEY (id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_squad_activities_squad_id_created_at " +
                    "ON squad_activities (squad_id, created_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_squad_activities_squad_id_is_read_created_at " +
                    "ON squad_activities (squad_id, is_read, created_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_squad_activities_user_id_created_at " +
                    "ON squad_activities (user_id, created_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS workout_invitations (" +
                    "id TEXT NOT NULL, " +
                    "squad_id TEXT NOT NULL, " +
                    "from_user_id TEXT NOT NULL, " +
                    "to_user_id TEXT NOT NULL, " +
                    "title TEXT NOT NULL, " +
                    "note TEXT, " +
                    "exercises_json TEXT NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "expires_at INTEGER NOT NULL, " +
                    "responded_at INTEGER, " +
                    "PRIMARY KEY (id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_workout_invitations_squad_id_created_at " +
                    "ON workout_invitations (squad_id, created_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_workout_invitations_squad_id_status_created_at " +
                    "ON workout_invitations (squad_id, status, created_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_workout_invitations_from_user_id_created_at " +
                    "ON workout_invitations (from_user_id, created_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_workout_invitations_to_user_id_created_at " +
                    "ON workout_invitations (to_user_id, created_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS host_sessions (" +
                    "squad_id TEXT NOT NULL, " +
                    "host_user_id TEXT NOT NULL, " +
                    "queue_json TEXT NOT NULL, " +
                    "rest_seconds INTEGER NOT NULL, " +
                    "started_at INTEGER, " +
                    "created_at INTEGER NOT NULL, " +
                    "PRIMARY KEY (squad_id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_host_sessions_squad_id_created_at " +
                    "ON host_sessions (squad_id, created_at)",
            )
        }
    }

    /**
     * v7 adds local reminder preferences, Health Connect read snapshots, and a
     * durable two-way sync cursor. Challenge progress also gains squad and time
     * columns so pull merges can use the same composite-index discipline as D1.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE challenge_progress ADD COLUMN squad_id TEXT NOT NULL DEFAULT ''",
            )
            db.execSQL(
                "ALTER TABLE challenge_progress ADD COLUMN created_at INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL("UPDATE challenge_progress SET created_at = updated_at WHERE created_at = 0")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_challenge_progress_squad_id_created_at " +
                    "ON challenge_progress (squad_id, created_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_challenge_progress_user_id_updated_at " +
                    "ON challenge_progress (user_id, updated_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS reminder_settings (" +
                    "user_id TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, " +
                    "lead_minutes INTEGER NOT NULL, " +
                    "reminder_hour INTEGER NOT NULL, " +
                    "reminder_minute INTEGER NOT NULL, " +
                    "include_rest_days INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY (user_id))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_reminder_settings_user_id_updated_at " +
                    "ON reminder_settings (user_id, updated_at)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS health_summaries (" +
                    "user_id TEXT NOT NULL, " +
                    "day_epoch INTEGER NOT NULL, " +
                    "steps INTEGER NOT NULL, " +
                    "distance_meters REAL NOT NULL, " +
                    "active_calories REAL NOT NULL, " +
                    "workout_minutes INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY (user_id, day_epoch))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_health_summaries_user_id_updated_at " +
                    "ON health_summaries (user_id, updated_at)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_health_summaries_day_epoch " +
                    "ON health_summaries (day_epoch)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS sync_state (" +
                    "user_id TEXT NOT NULL, " +
                    "last_pull_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY (user_id))",
            )
        }
    }
}
