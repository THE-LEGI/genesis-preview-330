# Update queue

One sentence per feature. This file is the single place for what is done, what is open and what is untested.

## Where we stand after Gen46
Gen46 is the base version for the new workflow. Updates 43 to 46 were built and checked on the computer and in the automatic test phone only. **None of them is tested on the owner's phone yet.** Testing starts from here, one area at a time.

### Not yet tested on the phone (test in this order)
1. Leaving the app and coming back: nothing closes, work continues, finished notice (43, 44).
2. Stop and sudden close: written text stays, cut-off answer returns (43).
3. Web search with summary, and whether Android still closes the app for memory (43).
4. "Watch", "Download", pictures and videos of a page, full picture quality (43, 44).
5. Share a link to Gen from another app; quick replies; Continue (44, 45).
6. Task list: plan, one approval, works alone, skip, stop, summary (45, 46).
7. Calendar entry and message draft (46).
8. Short menus and Developer mode (44, 46).

### Open after Gen46 (not built)
- **Memory:** no change to how much memory the model uses; needs measurements on the phone first.
- **Pause** in a task list (Stop and Skip exist).
- **Self-review** of searches that found nothing; **key facts** of reports as separate notes (reports are already reused as her own source).
- **One screen each** for online help, updates and backups: not merged, because the automatic phone test taps the current update screen.
- **Core, part two:** self-description modules and old typed commands are still in the core; they only react to exact phrases and are hidden from menus.
- **Passphrase once per session** when password protection is on.
- **German** for about 280 rare error messages.
- **"My files" on Android 7 to 9.**
- **Voice, parts 2 and 3:** see Update 47 below.

## Update 47 — natural voice, part 1 (Gen47)

### Done
1. **Natural voice** — a computer-made female voice (Kokoro-82M, free licence) that runs on the phone; not a copy of a real person.
2. **Voice engine in the app** — sherpa-onnx 2.0.4 is fetched at build time and checked by its checksum.
3. **Voice download** — 337 MB once from huggingface.co after you tap Download; checked by size and checksum; can be stopped and continued.
4. **Her own voice "Bella · relaxed"** — Bella's sound with a human way of speaking (Sarah's melody), a little slower; it is the default.
4a. **Mood for every breath** — eight melodies from calm to bright; good news is higher and quicker, a sorry lower and slower, and no two sentences are alike (`VoiceMood`, `VoicePlan`).
4b. **Ten more voices** — tap a voice to hear it; the last one tapped is kept.
4c. **One breath** — sentences that belong together are spoken in one go, so the melody runs across them like a person's.
5. **Own pronunciation** — 183,000-word list and rules (the/to/a, verb or noun, endings, USB, WhatsApp, unknown words) in `Phonemizer.java`.
6. **Smooth speaking** — the next sentence is made while the current one plays; every sentence has the same loudness.
7. **Memory care** — the voice needs 900 MB free to start, and gives its memory back after two minutes or when Android runs low.
8. **Speed readout** — the menu shows how fast the phone made the last answer.

### Sentence endings, measured (40 statements each; pitch at the end against the middle of the sentence)
| Voice | End vs middle | Endings that rise |
|---|---|---|
| Real speakers (3 people, 198 statements) | −2.4 to −3.4 semitones | 21 to 34 % |
| Bella alone | +0.2 | 50 % |
| Bella · relaxed | −2.1 | 10 % |

The measuring tool counts some human endings as rising by mistake, so the human share is an upper bound.

### Liveliness, measured (one answer with mixed moods)
| Voice | Melody inside a sentence | Pitch from breath to breath | Tempo from breath to breath |
|---|---|---|---|
| Real female speaker (Expresso, 45 sentences per feeling) | 13.7 semitones | differs by 2.9 semitones | differs by 16 % |
| Bella alone | 7.8 | 0.7 | 9 % |
| Bella · relaxed | 12.0 | 0.9 (lowest to highest 3.3) | 10 % |

Melody and endings are in the human range. The change from sentence to sentence is still well below a person's; this is work for Gen48 and Gen49.

### Checked on the computer, not on the phone
- A speech recogniser understood every word of a test answer in four voices.
- Not known yet: speed, memory use and sound on the Galaxy A54.

### Planned
- **Part 2 (48):** fixes from the phone test; a slider for how soft her voice is; she starts speaking while she is still writing.
- **Part 3 (49):** more feeling in the voice (calm, happy, serious by the text); British voices; fine tuning.

## Update 46 — ready for release (Gen46)

### Done
1. **Skip a task** — Stop in her browser window during a list asks: skip only this task, or stop the whole list.
2. **Memory card room check** — a download that does not fit on the card goes to the phone instead of failing.
3. **Calendar entry** — "create a calendar entry dentist" opens the calendar app filled in; you set the time and save.
4. **Message draft** — "write a message to 0170…: text" opens the messages app filled in; you send it yourself.
5. **Short media tools** — eight everyday tools in plain words; the full list shows in developer mode.
6. **Short storage menu** — free space and backups; the separate SD-card archive shows in developer mode.
7. **Short document menu** — Summary and Keywords; statistics, CSV and JSON show in developer mode.
8. **Short memory search** — notes and past chats; the two review tools show in developer mode.

## Update 45 — released (Gen45)

### Done
1. **Task list** — "Tasks:" with 2 to 5 tasks (or plus menu › Give her a task list); she plans the searches for all of them.
2. **One approval** — all tasks and all planned searches are shown once; one Start approves the whole list.
3. **Works the list off alone** — task after task, one report each, also while you are in another app (password protection off).
4. **Progress notice** — the notification shows "Task 2 of 5", never the content; its Stop ends the list.
5. **Closing summary** — one message: what is done, what stayed open, what was not reached.
6. **Continue** — a stopped or cut-off answer gets a "Continue" button.
7. **Asks back** — her model is told to ask one short question when a request is unclear.

### Moved to 46
- Pause and skip inside a list (Stop exists).
- Key facts of reports as separate notes (reports themselves are already reused as her own source).
- Self-review of searches that found nothing.
- Calendar entry and message draft as phone actions (maps, navigation, apps, call, alarm, timer exist).

## Update 44 — released (Gen44)

### Done
Cleanup
1. **Old web interface removed** — the core lost its unused browser interface and local server and is about a third smaller.
2. **Developer mode** — one switch under Advanced › Developer, off by default; developer entries and typed development commands only show when it is on.
3. **Developer place** — NEXUS, chat engine, package tools, workspace, charter, voice laboratory and diagnostics live there; nothing was deleted.
4. **Short Advanced page** — only self-test, error log, diagnostics and Developer.
5. **Simpler voice menu** — plain names, eight entries instead of ten.
6. **Simpler research menu** — "Learn a topic and keep it" and "Turn internet off"; the deep variants only in developer mode.
7. **App name** — the app is called "Gen" plus the update number (Gen44).

Interaction
8. **Share to GENESIS** — a link or text shared from another app lands in her message bar; you add what she should do and send.
9. **Quick replies** — under her own longer answers: Shorter, Simpler, More detail, Example.
10. **Finished notice** — one notification when work ends while she is not on screen, without content.
11. **Session stays when you leave** — with password protection off, online mode and reading aloud continue; the microphone always stops.
12. **Pictures and videos of an opened page** — work for a page you only opened or named.
13. **Refusal net** — if her model says it cannot open or show something, one tap opens the page in her browser view.
14. **Largest versions from the gallery** — one tap opens the page in her browser view with the file list.

## Update 43 — released

### Queue
(empty — everything below is built and tested on the computer, not yet on a phone)

### Done
1. **Stays open like a normal app** — with password protection off, leaving the app closes no window, hides nothing and does not lock.
2. **Works on in the background** — an answer, a search or a task keeps running after you leave, with a notification that can stop it.
3. **Nothing written is lost** — whatever ends an answer (stop, error, low memory), the text written so far stays in the chat.
4. **Answer safety copy** — while she writes, the answer is kept encrypted every few seconds and comes back after a sudden close.
5. **Model leaves memory before the browser view** — the language model and the browser engine no longer hold memory at the same time.
6. **Summary gets a second try** — after a search she waits a moment and tries again if memory was short, and names the real reason if it still fails.
7. **Earlier memory stop** — she stops writing sooner when free memory gets short, before Android closes her.
8. **Doubled entries removed** — the memory search menu, the research menu and the plus menu no longer repeat what the tabs already offer.
9. **"Watch" and "Download" understood** — short follow-ups open the last page in her browser view; for a download the file list opens by itself.
10. **Right full picture** — on a picture page she now takes the picture shown largest at its largest address, not a smaller neighbour.
11. **Model knows the browser view** — her language model no longer claims she cannot open or download from websites.

### Still open
- About 270 rarely seen error messages are still English only.
- The old web interface inside the core is not removed yet.
- With password protection on, leaving the app still locks after two minutes and closes windows; that is intended.
- Leaving the app still switches the online chat mode off; only local work and web searches continue.
- On Android 7 to 9 "My files" shows nothing; a memory card that fills up mid-download does not fall back to the phone.

## Update 42 — released
Web search offered and understood, second round, My reports, self-knowledge, exit reasons, memory watch, browser engine loss no longer closes the app.

## Update 41 — released
Real web search, tasks, self-test and error log, My files, full pictures behind previews, 89 German error messages.

## Ideas for later
- A licensed natural voice (English).
