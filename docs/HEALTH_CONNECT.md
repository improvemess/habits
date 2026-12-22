# Health Connect: fill in habits from Garmin and other apps

uHabits can fill in a measurable habit automatically from
[Health Connect](https://developer.android.com/health-and-fitness/guides/health-connect),
Android's shared store for health data. Garmin Connect, Fitbit, Samsung Health, Google Fit and
many other apps write into Health Connect; uHabits reads from it. There is no direct connection
to Garmin or any other vendor, and uHabits never writes anything to Health Connect.

The integration is off until you link a habit. It needs no internet permission.

## What can be read

| Source in the editor          | Value written into the habit | Day it counts for                                   | Appears                        |
|-------------------------------|------------------------------|-----------------------------------------------------|--------------------------------|
| Health Connect – Steps        | step count                   | the calendar day, midnight to midnight              | the next day                   |
| Health Connect – Sleep duration | minutes of sleep           | 18:00 the evening before to 18:00 (the day you wake up) | that day from 18:00 on     |

More data types (#527), all counted for the calendar day and written the next day. Choosing one
fills in a matching unit and step size while the unit field is still empty; durations use the
duration unit type.

| Group | Types | Per day |
|-------|-------|---------|
| Activity | Distance (km), active / total / basal calories (kcal), floors climbed, elevation gained (m), wheelchair pushes | sum |
| Exercise | Exercise duration (duration unit type) | sum |
| Exercise | Exercise sessions | number of sessions |
| Heart | Heart rate (average, lowest, highest), resting heart rate, heart rate variability (ms) | average / lowest / highest |
| Body | Weight, body fat (%), lean body mass, bone mass | latest measurement |
| Nutrition | Hydration (ml), calories eaten, protein, carbohydrates, fat, sugar, fiber (g), caffeine, sodium (mg) | sum |
| Vitals | Oxygen saturation (%), respiratory rate, body temperature (°C), blood glucose (mmol/L) | average |
| Fitness | VO2 max | latest measurement |

Each type asks for its own read permission, only when you pick it.

A day is only written once it is over, so the value is complete. Use a unit that matches:
"steps" for steps, and a duration in minutes (or the duration unit type) for sleep.

## Requirements

- **Android 14 or newer:** Health Connect is part of the system. Nothing to install.
- **Android 9 to 13:** install the
  [Health Connect app](https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata)
  from the Play Store first. If uHabits says Health Connect needs an update, update that app.
- An app that writes the data into Health Connect, e.g. Garmin Connect.

## Set up Garmin → Health Connect → uHabits

1. **Garmin Connect:** open the app, go to *More* (or your profile) → *Settings* →
   *Connected Apps* → *Health Connect*, turn it on and allow Garmin Connect to **write** steps
   and sleep. Menu names differ a little between Garmin Connect versions.
2. Sync your watch with Garmin Connect once, so that today's data reaches Health Connect.
   You can check it in Android's settings: *Settings* → *Security & privacy* → *Privacy* →
   *Health Connect* → *Data and access* (on Android 9–13: the Health Connect app).
3. **uHabits:** create or edit a **measurable** habit, e.g. "Walk" with unit "steps" and
   target 8000. Tap *Source*, choose *Health Connect*, then the data to read (for example *Steps* or *Sleep duration*).
4. uHabits explains what it reads and then shows Android's permission screen. Allow
   reading steps (or sleep). Where Android offers it, also allow **reading in the
   background**; otherwise uHabits can only read while it is open.
5. Save. uHabits fills in the last 7 days right away (only days that are still blank) and
   then keeps the habit up to date.

Other apps work the same way: turn on their Health Connect sync, then link the habit.

## When does uHabits read?

- Every 6 hours in the background, if the background permission was granted.
- Whenever the habit list is opened (this is the only time without the background permission).
- Right after a habit is linked, and right after a backup with linked habits is restored.

Each time, the last 7 days are checked. A day is filled in only while it is still blank:
an entry you typed in yourself is never overwritten, and neither is a value read earlier.
To have a day read again, empty the value in its entry dialog and confirm.

## Unlink or disconnect

- **One habit:** edit it and set *Source* back to *Manual*. Entries already filled in stay.
  This always works, even if Health Connect has been removed in the meantime.
- **Everything:** *Settings* → *Health Connect* → *Disconnect Health Connect*. This revokes
  uHabits' Health Connect permissions and unlinks every habit; entries stay.

The *Health Connect* section in the settings also shows whether Health Connect is available
and how many habits are linked.

## Backups

The database backup keeps which habits are linked. After restoring it on a new phone, the
habits stay linked, but Android's permission is not part of any backup: edit each linked
habit and choose its Health Connect source once more to grant access again. The CSV export
does not contain the link.

## Troubleshooting

- **"Health Connect isn't available":** on Android 9–13 the Health Connect app is missing;
  install it. Some devices without Google Play cannot use Health Connect at all.
- **Nothing is filled in:** check in Health Connect's *Data and access* that the data
  (e.g. steps) is there for the day and that uHabits has read access. Remember that steps
  appear the next day and sleep from 18:00.
- **Values only update when I open the app:** grant uHabits' "read in the background"
  permission in Health Connect's app permissions (Android 15+, or a recent Health Connect app
  on older versions).
- **A day has a wrong value:** empty the value in its entry dialog; the next read fills it in again from Health
  Connect.
- **Health Connect only keeps about 30 days of history for a newly connected app**, and
  uHabits only looks at the last 7 days, so older days are not filled in.
