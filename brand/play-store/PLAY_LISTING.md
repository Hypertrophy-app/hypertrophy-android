# Play Store listing kit

Everything in this folder is generated from `tools/build_store_assets.py` plus the
artwork in `art/`. Keep copy free of emojis and keep claims matched to shipped code:
the app requires a Clerk account, coaching runs on device, and nothing here is a
screenshot of the running app.

## Assets and Play Console slots

| File | Play Console slot | Size | Notes |
| --- | --- | --- | --- |
| `app-icon-512.png` | App icon | 512x512 | No alpha, no rounded corners baked in |
| `feature-graphic-1024x500.png` | Feature graphic | 1024x500 | Wordmark reads at thumbnail size |
| `phone-1-coach.png` | Phone screenshots | 1080x1920 | AI coach and rep counting |
| `phone-2-form.png` | Phone screenshots | 1080x1920 | Live form cues |
| `phone-3-sets.png` | Phone screenshots | 1080x1920 | Sets, tempo, rest |
| `phone-4-planner.png` | Phone screenshots | 1080x1920 | Builder and weekly planner |
| `phone-5-calendar.png` | Phone screenshots | 1080x1920 | Week, month, agenda |
| `phone-6-squad.png` | Phone screenshots | 1080x1920 | Squads and live status |
| `phone-7-challenges.png` | Phone screenshots | 1080x1920 | Challenges and rankings |
| `phone-8-progress.png` | Phone screenshots | 1080x1920 | Records and analytics |
| `tablet-7-1-planner.png` | 7-inch tablet screenshots | 1200x1920 | Pair with a real 7-inch capture |
| `tablet-7-2-squad.png` | 7-inch tablet screenshots | 1200x1920 | |
| `tablet-7-3-progress.png` | 7-inch tablet screenshots | 1200x1920 | |
| `tablet-10-1-coach.png` | 10-inch tablet screenshots | 1600x2560 | Pair with a real 10-inch capture |
| `tablet-10-2-calendar.png` | 10-inch tablet screenshots | 1600x2560 | |
| `tablet-10-3-progress.png` | 10-inch tablet screenshots | 1600x2560 | |

Play accepts 2 to 8 screenshots per form factor, each side between 320 and 3840
pixels with an aspect ratio between 16:9 and 9:16. The phone set is a full eight;
the tablet sets are three each.

The panels are promotional art and copy. Google expects store screenshots to show
the actual app, so capture the real screens on a device with `adb exec-out
screencap -p > shot.png` and place them beside these panels in the listing.

`canva/` holds the exported Canva designs that carry the same artwork for editing.
The Canva icon export is clean; the feature graphic and panel designs letterbox the
pasted art, so scale the image to fill inside Canva before exporting from there, or
use the rendered PNGs above.

## Listing copy

### App name (30 characters max, 29 used)

```
HYPERTROPHY: Strength Coach
```

### Short description (80 characters max, 65 used)

```
Offline-first strength training with on-device AI form coaching.
```

### Full description (4000 characters max)

```
HYPERTROPHY is a strength-training app built around one idea: the coaching should
happen on your phone, not on someone else's server.

ON-DEVICE AI COACH
Point the camera at your set. A 33-landmark pose model counts reps, measures range
of motion, tracks tempo, and calls out form faults while you lift. Detection runs
locally on the device, and camera frames are processed in memory and closed
immediately. No frames, no video, and no raw pose data are stored or uploaded.
Only compact workout summaries leave the app, and only for your signed-in account.

PLANNER AND CALENDAR
Build a session once, save it as a template, and schedule it across the week. Set
sets, reps, load, rest, and tempo per exercise. Move, copy, or reschedule a day,
mark rest days, and let smart rescheduling propose a new slot when you miss one,
using recent muscle recovery instead of guesswork. Substitutions are ranked by
movement pattern and muscle, so a busy rack does not end the session. Week, month,
and agenda views all read the same schedule.

TRAIN WITH YOUR SQUAD
Create a private group with a six-character invite code, or join with a link. See
who is training right now, send workout invitations, share a queue for a host-led
session, and talk in group chat. Stealth mode hides your presence, live set
progress, and workout attribution. Challenges, group goals, head-to-head battles,
and weekly rankings run on synced session summaries.

PROGRESS THAT ADDS UP
Session history with per-exercise detail, personal records with an Epley 1RM
estimate, a 90-day consistency heatmap, weekly and monthly comparisons, a front and
back muscle recovery map, and a trophy wall of achievements.

LOCAL FIRST, SYNC SECOND
Your training lives in a local database that the interface reads and writes
directly, so the app keeps working without a network. Completed sessions batch into
one sync payload, which keeps history moving across your devices without hammering
a server or the battery.

ALSO INCLUDED
Optional Health Connect import and export, local workout reminders, rest timers
that survive navigation, music controls from the workout screen, and matching light
and dark themes.

PRIVACY
No ads and no third-party analytics. Camera data never reaches a server. Sign-in is
handled by Clerk, and every local row is scoped to your account.

HYPERTROPHY requires an account to use. Runs on Android 9 and newer.
```

### What's new (500 characters max)

```
First release. On-device pose coaching with rep, range-of-motion, tempo, and form
feedback; workout builder and weekly calendar; squads with live status, chat, and
host-led sessions; challenges, goals, battles, and weekly rankings; progress
analytics with personal records and a consistency heatmap; optional Health Connect
import and export.
```

### Promo text and tags to reuse

- Tagline: `Train. Track. Triumph.`
- One-liners: `Your coach runs on your phone.` / `Coach, planner, squad, and progress in one place.` / `Reps counted, form checked, nothing uploaded.`
- Category: Health and Fitness. Content rating: Everyone.
