CREATE TABLE `squad_activities` (
  `id` text PRIMARY KEY NOT NULL,
  `squad_id` text NOT NULL,
  `user_id` text NOT NULL,
  `type` text NOT NULL,
  `title` text NOT NULL,
  `body` text NOT NULL,
  `payload_json` text DEFAULT '{}' NOT NULL,
  `created_at` integer NOT NULL,
  FOREIGN KEY (`squad_id`) REFERENCES `squads`(`id`) ON UPDATE no action ON DELETE no action,
  FOREIGN KEY (`user_id`) REFERENCES `users`(`id`) ON UPDATE no action ON DELETE no action
);
--> statement-breakpoint
CREATE INDEX `squad_activities_squad_created_idx` ON `squad_activities` (`squad_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `squad_activities_user_created_idx` ON `squad_activities` (`user_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `squad_activities_squad_user_created_idx` ON `squad_activities` (`squad_id`,`user_id`,`created_at`);
--> statement-breakpoint
CREATE TABLE `workout_invitations` (
  `id` text PRIMARY KEY NOT NULL,
  `squad_id` text NOT NULL,
  `from_user_id` text NOT NULL,
  `to_user_id` text NOT NULL,
  `title` text NOT NULL,
  `note` text,
  `exercises_json` text NOT NULL,
  `status` text DEFAULT 'pending' NOT NULL,
  `created_at` integer NOT NULL,
  `expires_at` integer NOT NULL,
  `responded_at` integer,
  FOREIGN KEY (`squad_id`) REFERENCES `squads`(`id`) ON UPDATE no action ON DELETE no action,
  FOREIGN KEY (`from_user_id`) REFERENCES `users`(`id`) ON UPDATE no action ON DELETE no action,
  FOREIGN KEY (`to_user_id`) REFERENCES `users`(`id`) ON UPDATE no action ON DELETE no action
);
--> statement-breakpoint
CREATE INDEX `workout_invitations_squad_created_idx` ON `workout_invitations` (`squad_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `workout_invitations_squad_status_created_idx` ON `workout_invitations` (`squad_id`,`status`,`created_at`);
--> statement-breakpoint
CREATE INDEX `workout_invitations_from_created_idx` ON `workout_invitations` (`from_user_id`,`created_at`);
--> statement-breakpoint
CREATE INDEX `workout_invitations_to_created_idx` ON `workout_invitations` (`to_user_id`,`created_at`);
