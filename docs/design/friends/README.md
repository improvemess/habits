# Friends and connected services: design

Design for the epic [#353](https://github.com/improvemess/habits/issues/353) and, for recording
entries, [#376](https://github.com/improvemess/habits/issues/376). It is the reference
for the app and for the web pages of
[habits-mcp-server](https://github.com/improvemess/habits-mcp-server) and
[habits-server](https://github.com/improvemess/habits-server).

- [mockup.html](mockup.html): clickable mockup. Download it and open it in a browser; it loads
  nothing from the network. Pick a screen on the left, then a state (normal, empty, loading,
  offline, error) and a theme (light, dark, pure black). The address can link to a view, for
  example `mockup.html#screen=share&state=error&theme=dark`. Buttons starting with "Demo:" stand
  for something that happens on another device.
- [WORDS.md](WORDS.md): the words to use, in English and German.
- [JOINT_HABITS.md](JOINT_HABITS.md): habits that are only done when every member did them.

The mockup fixes layout, order, wording and states. It does not fix the protocol: the emoji
verification is specified in
[habits-server#46](https://github.com/improvemess/habits-server/issues/46).

## Principles

1. **One word per thing**, taken from [WORDS.md](WORDS.md). Technical terms only under "Details".
2. **People first.** Name the friend ("Stop sharing with Anna?"), not the mechanism.
3. **One primary button per screen.** The next step is always on the screen: what happens, who has
   to act, what to do if it fails.
4. **Say what cannot be undone.** Whoever received something keeps it.
5. **Same look as the habit editor:** tinted background, rounded cards, small bold label above the
   value, one large pill button at the bottom.
6. **Colour never carries meaning alone.** Every state has a word as well.

## Structure and decisions

### Friends screen (#342, #346, #352)

- Entry point: a friends button in the toolbar of the habit list, not the overflow menu. A badge
  counts what waits for an answer (requests and offered habits).
- One screen replaces "Friends" and "Friend connections". Order: "Waiting for you", then one card
  per friend, then habits from old invite links. "Add a friend" is the button at the bottom.
- A friend card shows avatar, name, a status chip ("Checked", "Not checked", "Connected service"), the
  habits the friend shares (same row as in the habit list, read only) and one line "You share: ...".
  This answers "whose habit is it" without a name on every row.
- A habit opened from a friend card has the pill "From Anna · read only" ("From Anna · you can
  record" if allowed, see [Recording entries](#recording-entries-365)) and "Stop following". An
  ended share keeps its card and says so.
- Habits from a former invite link have their own card, "From an old invite link".
- Tapping the friend header opens the friend details: what each side shares, local name, compare
  emojis, safety number under "Details", "Remove friend".
- Own name: asked once, before the first code or request. Later changed with the avatar button in
  the toolbar of the friends screen.
- Avatar: circle with the first letter, tinted blue or teal (chosen from the friend's id, so it
  stays the same). The connected service has a rounded square with a spark icon in purple, so it is
  never mistaken for a person.
- Habit list: a small share icon behind the name of a shared habit (setting to hide it, content
  description "Shared"). Habit screen: a row "Sharing / Shared with Anna and 1 more" that opens
  "Who can see this habit", or the share screen if nobody can.

### Adding a friend (#347, #348, #349)

- First screen: "Show my code" (primary), "Scan a code", and "Paste a friend link" below "Far
  apart?". Sending the own link is on the "My code" screen.
- "My code" shows the QR code and moves on by itself when the request arrives. The server address
  is only under "Details", and on the confirm screen if it differs from the own one.
- Scanner: live preview, no shutter button. Without camera permission: pick a picture or paste.
- A link with `kind=mcp` shows "This is a connected service, not a person" with the privacy note. There
  is no checkbox to mark a friend as assistant.
- After sending, the screen says that the other person has to act. After the comparison the next
  step is "Share a habit with Anna".
- Notifications: "Anna wants to be your friend" (opens the request) and "Anna accepted" (opens the
  comparison); one per request. The permission is asked after the first code or request is shown,
  with the question "Should we tell you when Anna answers?".

### Comparing emojis (#345, habits-server#46, habits-mcp-server#50)

- Seven emojis, each with its translated name, in two centred rows (4 + 3), 40 sp. The names are
  what screen readers read; the emoji itself is hidden from them. The final count and table come
  from the protocol specification.
- Question: "Does Anna see the same, in the same order?" The answers are the buttons "They match"
  and "They don't match"; no checkbox, no extra confirmation. "Later" leaves the friend "Not
  checked".
- "They don't match" ends the request, shares nothing and explains why in plain words.
- The 60 digits are the "safety number" under "Details", in groups of five. They replace the emojis
  only when the other side runs an older version, and the screen says so.
- The design assumes the following, to be confirmed by the protocol specification: sharing with a
  friend who is not checked is allowed and labelled "Not checked yet"; the values needed for the
  emojis are stored, so that they can be compared offline (check export and import).

### Sharing a habit (#350)

- One screen: a switch per friend (the connected service is in the same list), "Add a friend", the period
  ("From today" or "Whole history") and one "Share" button, disabled while nobody is selected.
- Friends on another server stay in the list, disabled, with the reason.
- Turning on the connected service shows the privacy note.
- The server share is created in the background. A partial failure names who was not reached and
  offers a retry for only them.
- Success is one sentence: "Anna can now see "Running"".

### Managing access (#351)

- Title "Who can see this habit". One row per friend with "since" and "Stop sharing".
- One question, as a bottom sheet: what stops, what stays with the friend, and a switch "Also
  change the key" (off by default) that explains when it is worth it.
- The result uses names, never revision numbers or device counts. If a remaining friend did not get
  the new key, the screen says who and offers to send it again.

### Recording entries (#365)

Friends and connected services can check off a day or set a value, if the owner allows it
([habits-server#52](https://github.com/improvemess/habits-server/issues/52)). People and
assistants get the same switch, checks, warning and notification.

**Allowing** (#371)

- A switch "Can record entries" per friend and habit, off by default. It sits below the friend on
  "Who can see this habit" and, once the friend is selected, on the share screen.
- While it is on, a row "How far back" with minus and plus: "Today and yesterday" (default) up to
  "The last 7 days". Today alone is not offered.
- Turning it on for a friend who is not checked opens a sheet: "Compare emojis" (primary), "Allow
  anyway", "Cancel".
- The switch is hidden if the server cannot do it, and disabled without a connection.

**Owner** (#373)

- Entries are applied without asking. The notification channel "Changes by friends" is on by
  default, grouped per friend, with "Undo" per entry. The friend details have the switch "Tell me
  about entries".
- The habit screen has "Recorded by friends": day, value and "Recorded by Anna, 14:02" (the time
  the friend recorded it), with "Undo".
- Rejected entries are not notified.

**Friend** (#374, #375)

- The pill says "From Anna · you can record". Below the habit: the day, then one control by habit
  kind.
- The friend's phone does not learn "How far back"; only the owner's app knows it
  ([protocol](https://github.com/improvemess/habits-server/blob/main/docs/link-less-sharing.md),
  section 17). It offers "Today" and "Yesterday"; "Earlier day" opens the days before, up to 7 days
  including today. A day the owner does not allow ends as "Not saved" ("This day is too far back").

| Habit kind | Control |
| --- | --- |
| Yes or no, habits to quit | "Done" and "Not done"; "Remove my entry" for an own entry |
| Amount, record only | number with unit, "Add" (primary) and "Set as total" |
| Duration | duration picker, "Save" |
| Time of day | time picker, "Save" |

- There is no skip, and notes cannot be written. #370 has to confirm what "Done" means for a habit
  to quit.
- An entry is "Waiting", then "Saved", "Not saved" (with the reason) or "Undone". It is never shown
  as done in the friend's history before the owner's phone has confirmed it.
- Unlike sharing, recording works without a connection: the entry is kept and sent later.

### Web pages (habits-mcp-server#47 to #50, #44, #46; habits-server#48)

- Consent: one sentence saying who wants what, the visible note that server and operator can read,
  details expandable. New password with "Copy", or "Been here before?" with the existing one.
  Allowing also starts the web session, so the setup opens signed in (to be security reviewed).
- Setup in three steps: add to your phone, compare emojis, share a habit. New requests and habits
  appear by themselves; there is no refresh button.
- On a phone "Open in the app" comes before the QR code; on a wide screen the QR code comes first.
- The server address and a different server are under "Advanced"; the name shown in the app is
  "Connected service" unless the user changes it.
- A returning user sees friends and the habits they share. Sign out and "Delete all my data" are
  under "Advanced".
- Friend link landing page: two sentences about the app, "Open in the app", "Get the app". Used,
  expired and unknown links each name the next step. No names, no external resources.

### Assistant tools and chat cards (habits-mcp-server#51 to #53)

- Tool texts use the same words. With nothing shared: "Nothing is shared with you yet. Add this
  assistant as a friend in the app, then share a habit. Setup: <address of /friend>".
- A friend without a name is "a friend without a name", never an id.
- Cards in the chat (optional) reuse the tokens below: a card with habit name in the habit colour,
  "From Anna", streak and the last weeks; light and dark; same text answer without card support.

## Tokens

### Colours

| Token | Light | Dark | Pure black | Android attribute |
| --- | --- | --- | --- | --- |
| `bg` | `#F2F3F8` | `#121212` | `#000000` | `editorBackground` |
| `card` | `#FFFFFF` | `#212121` | `#1A1A1A` | `editorCard` |
| `line` | `#E4E7F0` | `#333333` | `#2E2E2E` | `editorLine` |
| `text` | `#424242` | `#F5F5F5` | `#EEEEEE` | `contrast100` |
| `muted` | `#5C657B` | `#B0B6C3` | `#B0B6C3` | `editorMuted` |
| `accent` | `#1565C0` | `#64B5F6` | `#64B5F6` | `colorAccent` |
| `on-accent` | `#FFFFFF` | `#101010` | `#101010` | new |
| `accent-soft` | `#DEE9F6` | `#263C4F` | `#263C4F` | new |
| `accent-soft-ink` | `#0D4A91` | `#A8D4FA` | `#A8D4FA` | new |
| `ok-soft` | `#DCF2EE` | `#1F3B37` | `#1F3B37` | `createBuildSoft` |
| `ok-ink` | `#09594F` | `#7FD4C4` | `#7FD4C4` | `createBuildInk` |
| `ai-soft` | `#E8E5F6` | `#2D2A4A` | `#2D2A4A` | `createQuitSoft` |
| `ai-ink` | `#3E3382` | `#B8B0F0` | `#B8B0F0` | `createQuitInk` |
| `warn-soft` | `#FFF1D6` | `#3D3118` | `#3D3118` | new |
| `warn-ink` | `#7A4A00` | `#FFD27A` | `#FFD27A` | new |
| `danger-soft` | `#FCE4E8` | `#44242B` | `#44242B` | new |
| `danger-ink` | `#B00020` | `#FF9AA8` | `#FF9AA8` | new |

Every text pair reaches a contrast of at least 4.5:1.

**Habit screens** (share, who can see it, stop sharing, results) replace `accent`, `on-accent`,
`accent-soft` and `accent-soft-ink` with colours derived from the habit colour, exactly as the
editor does (`HabitColorScheme` in `uhabits-core`: `main`, `onMain`, `soft`, `ink`). Friend
screens and web pages use the blue accent.

### Shape, spacing, type

| What | Value |
| --- | --- |
| Card radius | 20 dp |
| Banner and inner tile radius | 16 dp |
| Habit row in the list | 12 dp (as today) |
| Bottom sheet, top corners | 28 dp |
| Chips, pills, buttons | fully round |
| Spacing scale | 4, 8, 12, 16, 20 dp |
| Page margin / gap between cards | 16 / 12 dp |
| Row | at least 56 dp high, 18 dp left and right, 8 dp top and bottom |
| Divider inside a card | 1 dp, `line` |
| Avatar | 40 dp |
| Touch target | at least 48 dp |
| Title | 28 sp bold |
| Title of an empty or result screen, sheet title | 20 to 22 sp bold |
| Value in a row | 17 sp |
| Body | 15 sp |
| Button | 16 sp bold, no capitals, no letter spacing |
| Note | 13 sp |
| Label above a value, section heading, chip | 12 sp bold, `muted` |

Cards are flat: no shadow, no border.

### Buttons

| Kind | Look | Use |
| --- | --- | --- |
| Primary | 54 dp, `accent` fill, `on-accent` text | the next step, once per screen |
| Secondary | 48 dp, `accent-soft` fill, `accent-soft-ink` text | an equal alternative |
| Text | 48 dp, no fill, `accent` text | cancel, later, row actions |
| Destructive | 48 dp, `danger-soft` fill, `danger-ink` text | remove, stop sharing, "They don't match" |
| Disabled | `line` fill, `muted` text | not possible now; the screen says why |

Screen buttons sit at the bottom, full width, 8 dp apart. Confirmations are bottom sheets or
full screens rather than alert dialogs with three buttons.

## States

| State | Rule |
| --- | --- |
| Empty | One picture, one title, one or two sentences, and the button that fills the screen. |
| Loading | Lists: skeleton cards of the final size, no jumps; refreshing keeps the old content. Actions: a spinner with what is happening. The pressed button is disabled. |
| Offline | Amber banner "No connection" saying what still works. Cached content stays; actions that need the server are disabled. |
| Error | Red banner: what failed, what it means ("Anna still has access"), "Try again". Server names and technical text only under "Details". |

## Web pages

The web uses the same tokens as CSS custom properties, light by default and dark through
`prefers-color-scheme`. There is no pure black on the web: a browser cannot know the setting of the
app.

```css
:root {
  --bg: #F2F3F8; --card: #FFFFFF; --line: #E4E7F0; --text: #424242; --muted: #5C657B;
  --accent: #1565C0; --on-accent: #FFFFFF; --accent-soft: #DEE9F6; --accent-soft-ink: #0D4A91;
  --ok-soft: #DCF2EE; --ok-ink: #09594F; --ai-soft: #E8E5F6; --ai-ink: #3E3382;
  --warn-soft: #FFF1D6; --warn-ink: #7A4A00; --danger-soft: #FCE4E8; --danger-ink: #B00020;
  color-scheme: light dark;
}
@media (prefers-color-scheme: dark) {
  :root {
    --bg: #121212; --card: #212121; --line: #333333; --text: #F5F5F5; --muted: #B0B6C3;
    --accent: #64B5F6; --on-accent: #101010; --accent-soft: #263C4F; --accent-soft-ink: #A8D4FA;
    --ok-soft: #1F3B37; --ok-ink: #7FD4C4; --ai-soft: #2D2A4A; --ai-ink: #B8B0F0;
    --warn-soft: #3D3118; --warn-ink: #FFD27A; --danger-soft: #44242B; --danger-ink: #FF9AA8;
  }
}
```

- `1dp` and `1sp` in the tables are `1px` and `1/16 rem` on the web. Font: `system-ui`.
- One column, at most 480 px wide, usable from 320 px.
- Keep the strict CSP: no external resources or web fonts; styles and scripts only with the nonce.
  Icons are inline SVG.
- Visible focus (3 px `accent` outline), real `button` and `label` elements, status messages in a
  live region, errors with `role="alert"`.
- English and German from `Accept-Language`, `lang` set accordingly.

## Accessibility

- Text scales with the system font size; rows grow, emojis wrap.
- Every icon button has a content description ("Friends, 2 waiting").
- Chips and banners always carry words; colour only supports them.
- Loading animations stop when the system asks for reduced motion.
