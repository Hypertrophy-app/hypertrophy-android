CREATE TABLE `challenge_progress` (
  `challenge_id` text NOT NULL,
  `user_id` text NOT NULL,
  `squad_id` text NOT NULL,
  `display_name` text DEFAULT '' NOT NULL,
  `progress_value` real DEFAULT 0 NOT NULL,
  `updated_at` integer NOT NULL,
  `created_at` integer NOT NULL,
  PRIMARY KEY (`challenge_id`, `user_id`),
  FOREIGN KEY (`user_id`) REFERENCES `users`(`id`) ON UPDATE no action ON DELETE no action
);
--> statement-breakpoint
CREATE INDEX `challenge_progress_squad_created_idx` ON `challenge_progress` (`squad_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `challenge_progress_challenge_idx` ON `challenge_progress` (`challenge_id`);
--> statement-breakpoint
CREATE INDEX `challenge_progress_user_updated_idx` ON `challenge_progress` (`user_id`,`updated_at`);
--> statement-breakpoint
CREATE TABLE `health_summaries` (
  `user_id` text NOT NULL,
  `day_epoch` integer NOT NULL,
  `steps` integer DEFAULT 0 NOT NULL,
  `distance_meters` real DEFAULT 0 NOT NULL,
  `active_calories` real DEFAULT 0 NOT NULL,
  `workout_minutes` integer DEFAULT 0 NOT NULL,
  `updated_at` integer NOT NULL,
  PRIMARY KEY (`user_id`, `day_epoch`),
  FOREIGN KEY (`user_id`) REFERENCES `users`(`id`) ON UPDATE no action ON DELETE no action
);
--> statement-breakpoint
CREATE INDEX `health_summaries_user_updated_idx` ON `health_summaries` (`user_id`,`updated_at`);
--> statement-breakpoint
CREATE INDEX `health_summaries_day_epoch_idx` ON `health_summaries` (`day_epoch`);
