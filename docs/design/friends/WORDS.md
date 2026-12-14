# Word list: friends and connected services

One everyday word per thing, the same in the app, on the web pages and in the texts of the
assistant tools. German addresses the user as "du".

## Things

| English | German | Meaning | Do not use |
| --- | --- | --- | --- |
| friend | Freund | a person you are connected with | peer, identity, reader, friendship |
| connected service | verbundener Dienst | a program, such as an AI assistant or a home automation, that can read habits you share with it and record entries where you allow it | AI assistant as the name of the friend, MCP, MCP server, a product name |
| name | Name | what friends see; you can rename a friend on your phone | display name, label |
| code | Code | what one phone shows and the other scans; "friend code" (Freundescode) where needed | invite code |
| friend link | Freundeslink | the same invitation as text, to send | invite link (except for old ones) |
| request | Anfrage | somebody wants to be your friend | grant, pairing |
| emojis | Emojis | the pictures both sides compare | short authentication string, SAS |
| safety number | Sicherheitsnummer | the 60 digits, under "Details" | fingerprint |
| habit | Gewohnheit | | |
| shared habit | geteilte Gewohnheit | | share (as a noun), Freigabe |
| key | Schlüssel | what opens a shared habit | share key, revision, reader token |
| password | Passwort | signs you in on the assistant page | connect code, scope, token |
| phone | Handy | | device, client |
| server | Server | only under "Details" or "Advanced" | habits-server, sync server |
| Details | Details | technical information, closed by default | |
| Advanced | Erweitert | rarely needed settings on the web | |
| entry | Eintrag | what is recorded for one day | write, write request |
| joint habit | gemeinsame Gewohnheit | done only when every member did it, see [JOINT_HABITS.md](JOINT_HABITS.md) | group habit |
| member | Mitglied | a person who does a joint habit | participant, partner |

## Actions and states

| English | German | Do not use |
| --- | --- | --- |
| Add a friend | Freund hinzufügen | |
| Show my code | Meinen Code zeigen | |
| Scan a code | Code scannen | |
| Send request | Anfrage senden | |
| Accept | Annehmen | confirm, pin |
| Decline | Ablehnen | |
| Compare emojis | Emojis vergleichen | verify |
| They match | Sie stimmen überein | |
| They don't match | Sie stimmen nicht überein | |
| Later | Später | |
| Checked | Geprüft | verified, pinned |
| Not checked | Nicht geprüft | unverified |
| Share | Teilen | grant access |
| From today | Ab heute | |
| Whole history | Ganzer Verlauf | |
| Who can see this habit | Wer diese Gewohnheit sieht | readers, access list |
| Stop sharing | Nicht mehr teilen | revoke |
| Also change the key | Auch den Schlüssel wechseln | renew key, rotate |
| Stop following | Nicht mehr folgen | leave |
| record entries | Einträge erfassen | write, edit, change |
| Can record entries | Darf Einträge erfassen | write access, write mode |
| How far back | Wie weit zurück | days back, range |
| Today and yesterday | Heute und gestern | |
| The last 3 days | Die letzten 3 Tage | |
| Allow anyway | Trotzdem erlauben | |
| Waiting | Wartet | pending, queued |
| Saved | Übernommen | applied, synced |
| Not saved | Nicht übernommen | rejected, conflict |
| Undo | Rückgängig | revert |
| Together with | Zusammen mit | |
| Do it together | Gemeinsam machen | join |
| Just follow | Nur folgen | |
| Invite a friend | Freund einladen | add member |
| Send again | Erneut senden | resend |
| Waiting for {name} | Wartet auf {name} | |
| Continue alone | Allein weiterführen | copy |
| Just leave | Nur verlassen | |
| Set dormant | Ruhend setzen | deactivate |
| Count again | Wieder mitzählen | reactivate |
| Who leaves? | Wer geht? | |
| Remove from this habit | Aus der Gewohnheit entfernen | kick |
| Undone | Rückgängig gemacht | |
| Recorded by Anna | Von Anna erfasst | |
| Recorded by friends | Von Freunden erfasst | |
| Changes by friends | Änderungen von Freunden | |
| Tell me about entries | Bei Einträgen benachrichtigen | |
| Remove friend | Freund entfernen | |
| Try again | Erneut versuchen | |
| No connection | Keine Verbindung | offline mode |

## Recurring sentences

| English | German |
| --- | --- |
| Does Anna see the same, in the same order? | Sieht Anna dasselbe, in derselben Reihenfolge? |
| Anna has to accept. Then you both compare a row of emojis. | Anna muss die Anfrage annehmen. Dann vergleicht ihr eine Reihe Emojis. |
| What Anna already received stays with them. | Was Anna schon erhalten hat, bleibt dort. |
| Friends can only look, unless you allow them to record entries. Notes are never shared. | Freunde können nur ansehen, außer du erlaubst ihnen, Einträge zu erfassen. Notizen werden nie geteilt. |
| This is a connected service, not a person. | Das ist ein verbundener Dienst, keine Person. |
| It and the people who run it can read this habit while it answers you. | Er und seine Betreiber können diese Gewohnheit lesen, während er dir antwortet. |
| You see what was last received. | Du siehst, was zuletzt empfangen wurde. |
| Friend without a name | Freund ohne Namen |

## Recording entries

| English | German |
| --- | --- |
| Let Ben record entries? | Darf Ben Einträge erfassen? |
| You have not compared emojis with Ben, so it is not certain that this really is Ben. | Ihr habt noch keine Emojis verglichen. Deshalb ist nicht sicher, dass das wirklich Ben ist. |
| Your own entries always win. You see every entry a friend records, and can undo it. | Deine eigenen Einträge haben immer Vorrang. Du siehst jeden Eintrag von Freunden und kannst ihn rückgängig machen. |
| From Anna · you can record | Von Anna · du darfst erfassen |
| Earlier day | Früherer Tag |
| Anna may not allow it | Vielleicht erlaubt Anna das nicht |
| Done / Not done | Erledigt / Nicht erledigt |
| Add / Set as total | Dazuzählen / Als Summe setzen |
| Remove my entry | Meinen Eintrag entfernen |
| Waiting for Anna's phone | Wartet auf Annas Handy |
| Your entry is kept and sent later. | Dein Eintrag wird gespeichert und später gesendet. |

Why an entry is "Not saved" or "Undone", as shown to the friend:

| Status | English | German |
| --- | --- | --- |
| `conflict` | Anna already has an entry for this day. | Anna hat für diesen Tag schon einen Eintrag. |
| `superseded` | A newer entry of yours replaced it. | Ein neuerer Eintrag von dir hat ihn ersetzt. |
| `expired` | Anna's phone did not get it within 7 days. | Annas Handy hat ihn nicht innerhalb von 7 Tagen erhalten. |
| `rejected`, no permission | Anna does not let you record entries any more. | Du darfst bei Anna keine Einträge mehr erfassen. |
| `rejected`, date | This day is too far back. | Dieser Tag liegt zu weit zurück. |
| `rejected`, other | Anna's phone did not accept it. | Annas Handy hat den Eintrag nicht angenommen. |
| `undone` | Anna undid it. | Anna hat ihn rückgängig gemacht. |

Notifications for the owner, each with "Undo":

| English | German |
| --- | --- |
| Anna marked "Meditate" as done for today | Anna hat „Meditieren“ für heute als erledigt markiert |
| Anna marked "Meditate" as not done for today | Anna hat „Meditieren“ für heute als nicht erledigt markiert |
| Anna removed today's entry in "Meditate" | Anna hat den heutigen Eintrag in „Meditieren“ entfernt |
| Anna added 5 pages to "Read pages" today | Anna hat heute 5 Seiten zu „Lesen“ dazugezählt |
| Anna entered 30 min for "Meditate" today | Anna hat für heute 30 min bei „Meditieren“ eingetragen |
| Anna entered 22:45 for "Go to bed" today | Anna hat für heute 22:45 bei „Schlafen gehen“ eingetragen |
| Anna recorded 2 entries | Anna hat 2 Einträge erfasst |
| Nothing to undo. The entry was changed since. | Nichts rückgängig zu machen. Der Eintrag wurde inzwischen geändert. |

For another day, "today" becomes "yesterday" ("gestern") or the date.

Assistant pages and tool texts (habits-mcp-server#66, #67):

| English | German |
| --- | --- |
| Example App wants to read the habits friends share with it, and record entries where a friend allows it. | Example App möchte die Gewohnheiten lesen, die Freunde teilen, und dort Einträge erfassen, wo sie es erlauben. |
| Sent to Anna's phone, not saved yet. That usually takes up to 15 minutes. | An Annas Handy gesendet, noch nicht übernommen. Das dauert meist bis zu 15 Minuten. |

German texts name the friend instead of using "er" or "sie" where possible. English texts in the
app use "them", because the app does not know how a friend wants to be addressed; the mockup uses
"her" for its example person Anna only.
