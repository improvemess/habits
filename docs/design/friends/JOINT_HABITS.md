# Joint habits: design

A joint habit is done together: it only counts as done when **every member** has done it
(epic [#438](https://github.com/improvemess/habits/issues/438)).

Example: "10,000 steps a day". One member records 11,242. The day is not done yet, because another
member has no value or a value below 10,000.

## Model

- Every member keeps **their own habit** with their own entries.
- Every member shares that habit with **every other member** (full mesh), using the existing
  end-to-end encrypted sharing. The server does not change.
- A grant can only be issued by the owner of a share. So all members must be friends with each
  other; the app shows which friendship is missing.
- A common joint id links the habits. Members are identified by their canonical fingerprint and
  server URL. A joint habit has at most 8 members.
- Each app computes the joint result itself.

## Protocol

The encrypted share metadata gets an optional `joint` block. It is additive, the payload stays
`v: 1`.

```json
"joint": {
  "id": "<uuid>", "since": "2027-01-04", "createdBy": "<fingerprint>",
  "rev": 3, "updatedAt": 1798000000000, "by": "<fingerprint>",
  "cheatDays": "...", "dueDays": "...", "weeklyPlan": "...", "streakUnit": 0, "firstWeekday": 1,
  "members": [
    { "fp": "<fingerprint>", "server": "<url>", "since": "2027-01-04",
      "left": null, "name": "Anna",
      "dormant": [ { "since": "2027-02-01", "until": null, "at": 1801000000000, "by": "<fingerprint>" } ],
      "earlier": [ { "since": "2026-11-01", "left": "2026-12-01" } ] }
  ],
  "apart": []
}
```

- **Member list:** every member publishes their view. Views are merged as a set; a set `left` wins,
  the earliest date counts, joining again is a new membership. The order of syncs does not matter.
  A membership is identified by its `since`, which only the member's own device sets, once. `since`
  and `left` describe the current one, `earlier` the ones before. A current membership that another
  view lists under `earlier`, or a later `since`, replaces it; it moves to `earlier`, so it keeps
  counting. Somebody who leaves or is removed while still joining gets `since` = `left`, so they
  never counted. A new membership gets a first day after the earlier ones (the next day when
  everything happened on one day).
- **Dormant:** `dormant` lists the stretches in which a member does not count, from `since` until the
  day before `until`. It does not touch the membership, so coming back keeps the past. Stretches are
  identified by their `since`; of two versions the newest (`at`, `by`) wins.
- **Apart:** `apart` lists the counting members the publisher is no friend of any more.
- **Names:** `name` is what the member chose to show to friends (never a label somebody else gave
  them), if the publisher knows it. It is only shown, never stored, and tells an invited person who
  is missing. Everyone who can read the share sees it, also a reader who is not a member.
- **Settings:** the whole set is taken from the newest `(rev, updatedAt, by)`. A local change uses
  `rev = max(known) + 1`. Encoded histories are copied as they are, so time zones cannot shift
  start days. A member whose change was replaced is told who changed the settings.

## Joint result per day

The entries of a joint habit carry what the **group** did, so that a reader of one share does not
have to apply the rules below. It is part of the encrypted entry payload (the plaintext of an
entry's `data`, bound to share id and date as before). It is additive: `v` stays 1, readers ignore
what they do not know.

```json
{"v":1,"state":"VALUE","value":11242.0,"joint":{"done":false,"doneCount":1,"memberCount":3}}
```

| Field | Type | Meaning |
| --- | --- | --- |
| `done` | boolean | Every counting member did it. |
| `doneCount` | integer | Counting members who did it. |
| `memberCount` | integer, at least 1 | Counting members, **without** the excused ones (skip or pause). |
| `from`, `to` | `YYYY-MM-DD`, optional | First and last day of a week, month or year unit, both inclusive. Both are absent for the unit of one day, the day of the entry. |

- `state` and `value` still say what the **publisher** entered, `joint` what the group did. They are
  independent: `state` can be `YES` while `done` is false (others are missing), and `done` can be
  true while `state` is `SKIP` (the publisher is excused and the others did it).
- A day without an own entry has `"state":"UNKNOWN"` (no `value`), which already means "no entry".
  Such a day must not be counted as a check-in of the publisher:

```json
{"v":1,"state":"UNKNOWN","joint":{"done":false,"doneCount":2,"memberCount":3}}
```

- **No `joint` means there is no result for that day**, not that the group missed it: the day
  belongs to no unit of the publisher (not counting yet, not due, everybody excused) or the
  publisher's app is older. A later version of an entry without `joint` withdraws the earlier one.
- `done` is false when a member missed the unit but used a cheat day; streaks and cheat days are not
  published. `memberCount - doneCount` is the number of members who did not (yet) do it. That
  includes members whose data has not arrived on the publisher's device.
- The result is what the publisher's device knows. A running unit can change in both directions;
  for "at most" targets today's `done` is provisional. Every member publishes their own view, and
  views can differ until all devices have synced.
- After the publisher left the joint habit nothing is sent any more; the old values stay.

### Longer units

For week, month and year units there is one entry per unit with `joint`, carrying `from` and `to`.
To find the result for day X, take the `joint` with `from <= X <= to`; if several match, the one of
the latest entry date. A reader must not rely on which day in the range the entry has.

Calendar periods (the writer uses the first day of the period, or the first shared day if that is
later), here the week from Monday 4 January:

```json
{"date": "2027-01-04", "data": {"v":1,"state":"UNKNOWN",
  "joint":{"done":true,"doneCount":2,"memberCount":2,"from":"2027-01-04","to":"2027-01-10"}}}
```

`date` is the unencrypted date of the entry, `data` the decrypted payload.

Rolling periods (not per calendar week or month) move every day. The entry date is `to`, and only
the window ending on the publisher's today is kept up to date; earlier ones show what was known
while they were current:

```json
{"date": "2027-01-13", "data": {"v":1,"state":"YES",
  "joint":{"done":false,"doneCount":1,"memberCount":2,"from":"2027-01-07","to":"2027-01-13"}}}
```

A week is 7, a month 30 and a year 365 days here.

### When it is sent

An entry is sent again when its `joint` changes: after entries of members arrived, and after a
change of the membership (join, leave, remove, dormant), the settings or pauses. An unchanged result
sends nothing. The app remembers per share what it sent (`ShareJointDays`); after a key rotation
these days are sent again with the other entries. Days before `historyStart` are never sent.

## Shared and personal settings

| Shared by all members | Personal |
| --- | --- |
| name, type, unit, target, frequency, interval, calendar period, count days | colour, categories, list, position |
| fixed weekdays, weekly plan, streak unit, first weekday, avoided since | reminder, archive, streak display, notes |
| cheat day rule | Health Connect source, pauses, the stock of cheat days |

A joint habit always has its own cheat day rule (no "follow the global level") and cannot be
record-only.

## Completion

- A member counts in a unit (day, week, month or year) if they belong to the group for the whole
  unit: from the first full unit after joining, until the unit before leaving or becoming dormant.
- Every member is evaluated with their own entries, skips, pauses and cheat days; the stock starts
  when they join.
- A unit is **done** if every counting member did it, **bridged** if nobody missed it and someone
  used a cheat day, **missed** if someone missed it without a cheat day, **open** while someone can
  still do it or their data has not arrived.
- A skipped or paused member is left out of that unit. If everyone is excused, the unit is neutral.
- Weekly goals: everyone reaches their own goal in the week, not necessarily on the same day.
- "At most" targets: a missing entry counts as fulfilled and is shown as provisional today.
- Dates are each member's local dates; nothing is converted. The week starts as for the creator.

Reminders, "hide completed" and sorting stay personal: they look at your own entries only. So do
the CSV export and the events for Home Assistant.

In the app the joint result is a view of the own habit (`Habit.overall`), computed from stored data
only. A unit that a member has not done counts as pending, not as missed, while their data was last
fetched on a day of that unit or before it. A past pending day keeps your own check mark (shown dimmed
in the calendar) and does not add to the streak.

## Membership

- **Invite:** every member may invite. The invited person accepts the share as usual and then
  chooses "Do it together" or "Just follow".
- **Join:** the app creates the member's own habit from the metadata. Members who are pinned friends
  grant each other without asking. A member counts once all connections are in place: they are
  friends with every current member (joined or only invited), have granted all of them and receive
  the habit of everyone who counts.
- **Accepting without asking:** a grant is only taken over silently from a pinned friend who is a
  member of a joint habit the user created or joined, and only for their habit of that joint habit.
  What a share is about is known after redeeming it, so a grant of such a member is redeemed at
  once; if it turns out to be another habit, it is held until the user accepts or declines it.
- **Joining again:** somebody who left or was removed can be invited again by any member. The
  invitation is a new membership next to the earlier ones. It reaches them through the habit of the
  member they still follow, which gets access again, with a notification; "Do it together" only
  counts an invitation that lists their earlier membership. The new habit starts with their entries,
  notes and pauses up to the day they left; the old habit stays archived as it was (`ENDED`, stored
  under its own id). Their old share ends. The others keep what they received for the earlier
  membership and read it together with the new habit.
- **Own share:** shared from the day of creating or joining. Somebody who stops sharing it is not
  shared again automatically.
- **Leave:** choose "Continue alone" (preselected, a personal copy with your own history) or
  "Just leave". The joint habit is archived and frozen in both cases: its state is `ENDED`, nothing
  of the others is merged any more, and the group result is evaluated as of the day of leaving.
  The others keep your past data; you stop counting.
- **The same choice** is offered to somebody who was removed, and to the last one when everybody
  else left.
- **Ending the access:** neither side cuts the other off before it is known there. The others
  revoke the reader of somebody who is gone once that member's own published list says so (or their
  share ended). The one who left stops sharing once everybody they granted took their access away.
  After 30 days neither waits any longer.
- **Remove:** only the creator (any member once the creator has left). Every device revokes its own
  reader for the removed member, as above. The removed member counted until the day before.
- **Dormant:** any member may set a member who counts dormant and back, also themselves; until then
  an inactive member blocks the group. Days before the change stay as they were. A dormant member is
  still a member: "everybody else left" does not count them as gone.
- **Friendship ends** between two members: the group is marked incomplete and asks who leaves (a
  banner and one notification). The two can leave, whoever may remove members can remove one of
  them, or they become friends again. Access is granted again then.
- **Archive:** leaves the group after asking ("Continue alone" or "Just leave"), then the habit stays
  archived.
- **Delete:** leaves the group after asking. The habit is archived at once and deleted when the own
  share has ended, i.e. once the others know (at the latest after 30 days); deleting it right away
  would end the share before they learn about the leave. Taking it out of the archive keeps it.
  *Delete all data* does not wait.

## Screens

- **Editor:** "Together with" picks one or more friends (new habits only).
- **Offer:** "Do it together" or "Just follow".
- **List:** state "I am done, others are missing" with a counter such as 2/4.
- **Detail:** card "Together with ...": per member today's state, age of the data and remaining cheat
  days; invite, remove, leave; hint for a missing friendship.
- **Notifications:** everyone is done (on); only you are missing (off); a member joined or left.

While you are done and others are not, the app syncs every 15 minutes. It also syncs when the
habit list opens and after an own entry.

## Notifications

- Each notification comes once: "everyone is done" and "only you are missing" once per habit and
  unit (day, week, month or year).
- About the past only what happened yesterday.
- What your own entry completes is not notified, you see it anyway. What Health Connect, a friend
  or another app records is.
- "At most" and avoided habits count a missing entry as done, so "everyone is done" comes only
  once the day is over and everyone's data was fetched after it; "only you are missing" is not
  used for them.
- "Joined" is told once the member counts, "left" only for somebody who counted before.

## Words

See [WORDS.md](WORDS.md).

## Known limits

- Without push, another member's value arrives with the next sync.
- Health Connect steps are recorded the following day, so such a habit is jointly done a day later.
- Every member needs an app version with this feature.
