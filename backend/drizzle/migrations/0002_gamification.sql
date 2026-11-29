ALTER TABLE `challenges` ADD `created_by` text DEFAULT '' NOT NULL;
--> statement-breakpoint
CREATE TABLE `group_goals` (
  `id` text PRIMARY KEY NOT NULL,
  `squad_id` text NOT NULL,
  `title` text NOT NULL,
  `metric_type` text NOT NULL,
  `target_value` integer NOT NULL,
  `starts_at` integer NOT NULL,
  `ends_at` integer NOT NULL,
  `created_at` integer NOT NULL,
  `created_by` text DEFAULT '' NOT NULL,
  FOREIGN KEY (`squad_id`) REFERENCES `squads`(`id`) ON UPDATE no action ON DELETE no action
);
--> statement-breakpoint
CREATE INDEX `group_goals_squad_ends_idx` ON `group_goals` (`squad_id`,`ends_at`);
--> statement-breakpoint
CREATE INDEX `group_goals_squad_created_idx` ON `group_goals` (`squad_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `group_goals_created_by_created_idx` ON `group_goals` (`created_by`,`created_at`);
--> statement-breakpoint
CREATE INDEX `challenges_squad_created_idx` ON `challenges` (`squad_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `challenges_created_by_created_idx` ON `challenges` (`created_by`,`created_at`);
--> statement-breakpoint
CREATE TABLE `battles` (
  `id` text PRIMARY KEY NOT NULL,
  `squad_id` text NOT NULL,
  `challenger_id` text NOT NULL,
  `opponent_id` text NOT NULL,
  `metric_type` text NOT NULL,
  `target_value` integer NOT NULL,
  `starts_at` integer NOT NULL,
  `ends_at` integer NOT NULL,
  `created_at` integer NOT NULL,
  FOREIGN KEY (`squad_id`) REFERENCES `squads`(`id`) ON UPDATE no action ON DELETE no action,
  FOREIGN KEY (`challenger_id`) REFERENCES `users`(`id`) ON UPDATE no action ON DELETE no action,
  FOREIGN KEY (`opponent_id`) REFERENCES `users`(`id`) ON UPDATE no action ON DELETE no action
);
--> statement-breakpoint
CREATE INDEX `battles_squad_ends_idx` ON `battles` (`squad_id`,`ends_at`);
--> statement-breakpoint
CREATE INDEX `battles_squad_created_idx` ON `battles` (`squad_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `battles_challenger_created_idx` ON `battles` (`challenger_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `battles_opponent_created_idx` ON `battles` (`opponent_id`,`created_at`);
