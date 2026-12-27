# Update queue

One sentence per feature. This file is the single place for what is done, what is open and what is untested.

## Where we stand after Gen50
Gen46 is the base version for the new workflow. Updates 43 to 50 were built and checked on the computer and in the automatic test phone only. **None of them is tested on the owner's phone yet.** Testing starts from here, one area at a time.

### Not yet tested on the phone (test in this order)
1. Leaving the app and coming back: nothing closes, work continues, finished notice (43, 44).
2. Stop and sudden close: written text stays, cut-off answer returns (43).
3. Web search with summary, and whether Android still closes the app for memory (43).
4. "Watch", "Download", pictures and videos of a page, full picture quality (43, 44).
5. Share a link to Gen from another app; quick replies; Continue (44, 45).
6. Task list: plan, one approval, works alone, skip, stop, summary (45, 46).
7. Calendar entry and message draft (46).
8. Short menus and Developer mode (44, 46).
9. Tasks: second try with her own simpler words, pause and continue, key facts kept (47, 48).
10. Password protection on: one passphrase per session (47).
11. Task report: her own verdict line and the plain sentence when the pages do not answer (48).
12. Memory → "What I learned": list, open, delete; a chat answer that uses a key fact names it under the answer (48).
13. Memory → "Self-study" on, leave Gen open and untouched: she starts by herself, says what she searched, Stop works, at most 3 a day (48).
14. Memory → "Learning goals": suggest, approve, remove; with self-study on she works on a goal and writes a report (49).
15. Fact check in self-study: the key fact gets ✓ or ⚠ on "What I learned", and she reports it in the chat (49).
16. Memory → "Learning diary" shows her own searches and what comes next; leave Gen during a self-study search and it still finishes (49).
17. Ask something an earlier report covers: the answer names the report and offers a fresh web search (49).
18. Give a task on a topic she has key facts about: the approval says so and the searches go for what is missing (50).
19. Memory → "Self-study" → "Per day": change the number; the diary shows it (50).
20. Disputed key fact gets a third page; a failed search of her own is tried once more after three days (50; needs several days).

### Open after Gen50 (not built)
- **Memory:** no change to how much memory the model uses; needs measurements on the phone first.
- **Self-study in the background:** a planned search finishes after leaving Gen, but she only begins while Gen is open and unlocked; nothing starts while it is locked or closed.
- **One screen each** for online help, updates and backups: not merged, because the automatic phone test taps the current update screen.
- **Core, part two:** self-description modules and old typed commands are still in the core; they only react to exact phrases and are hidden from menus.
- **German** for error messages with changing parts and for developer messages.
- **"My files" on Android 7 to 9.**
- **Voice:** closed by the owner's decision; the phone's own voice stays.

## Update 51 — fixes from the phone test (version 51.0.0)

### Phone test, block 1 (leaving, coming back, stopping)
- Step 1 (leave during an answer): **ok** on the owner's phone. Note: at the answer limit the owner had to tap "Continue".
- Step 2 (finished notice): **ok**. Step 4 (Stop keeps the text): **ok**. Step 5 (unsent message stays): **ok**.
- Step 3 (sub-menu stays open): not done yet, the instruction was unclear.
- Step 6 (swipe Gen away mid-answer): she finishes the answer and the app loads after that; the answer is kept. The wait had no explanation (fixed below).

### Phone test, block 1: all steps ok (owner, Gen50)

### Phone test, block 2 (web search)
- Step 1 (search with summary and sources): **ok**. Step 2 (leave while she reads): **ok**.
- Step 3 (weather question): **bad** — she invented the weather ("cloudy, 15 °C"), asked for a link, and no web-search line appeared (fixed below, points 4 and 5).

### Fixed so far
4. **Live information** — weather, news, prices and results: with web on she proposes the web search right away (shown first); with web off she is told not to invent and not to ask for a link.
5. **Web offer** — "I can't check real-time data" and similar sentences of hers now also bring the line that offers a web search.
6. **Long answers** — an answer that reaches its length limit continues once by itself; the owner asked for this.
1. **Formatting while she writes** — bold, headings and lists now show during writing, not only in the finished answer; before, the raw signs (`**`, `###`) were visible until she was done.
3. **Reopening after closing mid-answer** — while the answer started before closing is still being finished, Gen now says so instead of a bare "Working…".
2. **More formatting** — `*italic*`, larger `#`/`##` headings, smaller `###` headings and dividing lines (`---`) are shown properly.

## Update 50 — released (Gen50)

### Done
1. **Plans with her knowledge** — fitting key facts go into the planning prompt of a task, and the approval dialog says how many she already has.
2. **Third page** — a disputed key fact gets one search for a third independent page; it is confirmed again, stays disputed, or stays as it is when nothing is clear.
3. **Second chance** — a self-study search that found no readable page is tried once more after three days with other words; the diary marks it.
4. **Searches per day** — the owner sets 1 to 6 searches of her own per day in the self-study dialog.
5. **Build** — the test library (org.json) is stored in the repository and checksum-verified, so the build no longer depends on a download server that answered "too many requests".

### Not tested on the phone
- Everything above; steps 18 to 20 of the test order.

## Update 49 — released (Gen49)

### Done
1. **Fact check** — in self-study she looks for a second page from another site for a key fact and marks it confirmed or disputed; her verdict is checked against the page.
2. **Learning goals** — she proposes up to three topics the owner asked about at least three times and that she does not know yet; only goals the owner approves are worked on.
3. **Learning diary** — one page lists her own searches with their result and says what she would do next; the stored log holds numbers only.
4. **Finishes in the background** — a self-study search she has planned starts and ends after the owner left Gen; she still only begins in the open, unlocked app.
5. **Own report first** — a report that covers an ordinary question goes to the local model; a used report is named under the answer with a line for a fresh web search.

### Not tested on the phone
- Everything above; steps 14 to 17 of the test order.

## Update 48 — released (Gen48)

### Done
1. **Self-study** — with the owner's switch on (off by default) she searches by herself for what her own reports left open: only while Gen is open, unlocked and untouched, at most 3 a day, each point once, and she says in the chat what she did.
2. **Own verdict** — every task report says whether the pages answered the task (yes, partly, no), checked against the pages; "no" is said plainly on top and offers the next search.
3. **Second try from her model** — the simpler search words are written by her model; the key-word searches stay as fallback and for lists.
4. **"What I learned"** — a page on the Memory tab lists the key facts with task and source; single facts can be deleted.
5. **Key facts in chat** — a fitting key fact goes to the local model with an ordinary message; a fact the answer really uses is named under it with its source.

### Not tested on the phone
- Everything above; steps 11 to 13 of the test order.

## Update 47 — released (Gen47)

### Done
1. **Second try** — a task whose searches find no readable page proposes simpler search words once; the owner sees them first.
2. **Second try in a list** — the alternative search (🔁) is part of the one approval and only runs when the first searches find nothing.
3. **Key facts** — up to five statements of a report that name a page are kept as single notes with their source.
4. **Pause** — Stop in her browser window offers Pause; "continue list" or one tap goes on; locking drops a paused list.
5. **Passphrase once per session** — with password protection on, one correct passphrase covers the actions until she is locked; password settings and backups always ask.
6. **German errors** — 340 fixed error messages have a German version (`ErrorsGerman.java`).

### Decided
- **Voice:** stays the phone's own voice. The natural-voice work (branch `update-47`) is parked and not part of the app.

### Not tested on the phone
- Everything above; add it to the test order as step 9 (tasks: second try, pause, key facts) and step 10 (password protection on: one passphrase per session).

## Update 46 — released (Gen46)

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
- She answers questions about her own app exactly: where a switch is, how to change the language, how to load a book (after Gen78).
- A licensed natural voice (English).

Block 3 (browser window), result so far: opening a website works. Wishes of the owner, built but not tested on a phone:
7. Full screen: Gen and her browser window hide the phone's top bar (swipe from the top shows it); switch in Settings → General.
8. The browser buttons ("Files", "Read page") stay at the top and are larger (owner: top is fine once the phone bar is gone).
9. Files list: one tap on ⬇ downloads directly, no second question; a download a page starts by itself still asks.
10. Videos: media volume at zero is shown with a one-tap fix; volume keys change the media volume.
11. The sound of a video can be heard alone and saved as its own file (⋮ menu, Audio tab).
12. Sign-in: the owner signs in by hand in her browser window; the sign-in is kept on the phone and used for downloads. She never types or reads a password. Payment (402) stays blocked.
13. Files list: a small square picture in front of every picture row instead of the purple circle.
14. Preview rows: one tap gets the full picture from its own page and shows it; the arrow saves the full picture. The question "Open its page / Show this preview" is gone.
15. Video rows show a frame of the video and its length; sound rows show only the length of their video.
16. Picture screen: the ⋮ menu offers "Download" and "Open website" (the page the picture comes from).

## Update 52 — body check, window design, card by default (version 52.0.0)
1. Window design: every small window is a dark rounded card with a violet edge; buttons are real buttons (main one filled, others outlined); list choices are separate rows. Texts and behaviour unchanged.
2. Memory card by default: with a card in the phone, picture models, the vision model and creations move there by themselves; a later choice for the phone stands.
3. Body check: she measures battery, heat, working memory, storage, running time and her own endings, about once an hour, compares with what is usual and warns on serious findings.
4. Body check, apps: with Android's "Usage access" switched on by the owner she lists most used apps, longest in the background, most data (with unusual jumps), largest apps and new or updated ones.
5. Body check, battery per app: her own estimate (battery drop shared by time on screen), marked as an estimate; a button opens Android's own battery page. No way around Android's protection is built.

## Update 53 — new look, one notification, loading bar (version 53.0.0)
1. One notification: answering in the background, the open session and creating share one notification; the most important active one is shown.
2. New look of Gen everywhere: a G with a sprout. App icon, her picture in the app, widget and notifications, and one-colour in the phone's top bar. Replaces the face picture on the owner's wish.
3. Loading bar in the notification while she downloads a model or a file, or moves data to the card.

## Update 54 — released inside Gen55
1. Main screen: the G stands free, without the dark square behind it.
2. Windows with a list (for example Updates) are as tall as their choices, so all are seen without scrolling.
3. Windows with much text: the buttons always stay visible; the text scrolls instead.
4. She explains her body check: asked about the phone ("why is my phone slow?") she answers in her own words from measurements taken at that moment, without inventing numbers.
5. Weekly phone report: once a week a notification with the week in a few lines (battery use, warmest battery, least free memory, storage change, her own endings); also in the body check.

## Update 55 — released as Gen55 (55.0.0)
1. Big job: write "Job: …" (or + → "Give her a big job") with one big goal; she splits it into up to 8 steps herself and shows every step and search once for your approval.
2. She works through the steps alone, also with the app in the background, and writes one report per step.
3. One result at the end: written by her from her own step reports, kept as a note and listed under "My reports".
4. Nothing is lost: where a job or task list stands is kept encrypted; after a closed app it comes back paused and waits for your tap.

## Update 56 — released as Gen56 (56.0.0)
1. Formatting everywhere: every window shows headings, bold, points and lines as real formatting instead of the marks (# and **).
2. Release notes appear only in the app's language.
3. One Gen in the notification bar: all her notices fold into one panel that opens to show each of them.
4. Self-test: the web check asks both search services a real test search and says the result in words, instead of "HTTP 400".
5. She decides how long to think: not at all for small talk and simple facts, briefly for a question with a twist, fully for reasoning, step by step for problems with several parts; the status line and the answer details say which.
6. Bigger brain: the large model (Qwen3 4B) now counts as fitting for 8 GB phones, and once she offers it when a smaller one is installed; nothing downloads without a tap.

## Update 57 — released as Gen57 (57.0.0)
1. She learns from your words: a correction in chat ("No, …") or a standing rule ("From now on …") is kept as a lesson and used in later answers that fit.
2. Every lesson is shown the moment she keeps it, with Undo.
3. Memory → "What I learned from you": all lessons with how often each was used; forget one, forget all, or switch learning off.
4. No pleasing: ratings (👍/👎) no longer change how she writes; a 👎 "wrong" still removes that answer from her context.

## Chess plan after Gen58 (owner decisions, 2026-12-22)
- Pieces slide (speed setting); drag as well as tap; light vibration (can be off); small celebration and result card at mate.
- Taken pieces of both players shown very small in a nice design — owner chooses from suggestions first.
- NO "confirm move" tick (owner refused).
- Weak levels make human mistakes; she adjusts her level to the owner; opponents with character; the owner's own Elo.
- Analysis: accuracy %, labels per move, "retry your mistakes", a short but good explanation why a move was bad (may be longer than one sentence), "show threat", win bar (off by default), opening names.
- 1,500 offline puzzles, no timer, no daily limit, no streak — all free to do at any time.
- 250 achievements from very easy to very hard, each with a short name and one sentence.
- Statistics; chess clocks; the last 20 games kept (save/share/load); high-contrast look and spoken moves.
- Openings, self-training, measured Elo, Stockfish as teacher (as agreed before).
## Golden rule (recursive self-improvement) — owner wants all three parts
- Daily growth inside her: improve knowledge, tools and chess, measure it, keep only what is better, undo the rest.
- Daily update ideas: a short report "this is weak in me, this is my fix"; the owner says yes, then it is built.
- Growth log: one page with what she improved each day.
- She never changes her own safety rules; installing an update always needs the owner's tap.

## Update 79 — built, not released (Gen79)
1. Her face is more feminine (the owner's design 12): two lashes at the outer corner of each eye, thin arched brows and a small red mouth.
2. Her eyes are soft shapes with lids, a light shade and two white light points, and every mood has its own: from a wide oval (curious, surprised) to a soft square (focused); happy eyes close into two soft arches.
3. Every mood has its own mouth: a line, a smile, a laugh with a tongue, a round o (surprised), a wave (unsure), one corner up (sure).
4. Every mood has its own movements by single timers (nod, look around, read along the lines, hop, yawn), and a minute after the last event she keeps still unless she works.
5. A change of mood flows: the eyes lead, the head dips and turns in an arc, mouth and sign follow; surprise comes at once without a blink.
6. When she looks aside her face turns like a real head: lashes, brows and mouth stay in place, the left lashes are the exact mirror of the right ones, and both eyes keep one size.
7. A small sign on a badge at the top right shows her mood: hourglass (thinking), question mark (unsure), magnifier (curious), z (tired, resting), and more.
8. All 17 moods are used now: she reads while the line under her name says so, she is proud when her own work passed its check, and she is tired while the battery is low.
9. The online build measures more than 70,000 faces (moods, movements, blinks, changes): no shape cuts itself, nothing touches or leaves her head, nothing jumps.
10. She can no longer claim that she changed her own face, look or app: such a reply is replaced by the true answer, and a request to change herself carries the true facts.
11. A link to a picture or file host that nobody gave her is taken out of her reply, and she says so.

## Update 78 — released (Gen78)
1. Fixed answer form (llama.cpp grammar): the engine holds her to name, code and three tests, so an answer can no longer break off or run without end.
2. Referee step: when one of her own tests disagrees with a program that ran cleanly, she first works out which of the two is right; the owner's examples are never changed.
3. The workshop reads small-model answers tolerantly (quotes, other function names, line breaks, repeated tests).
4. A worked example instead of placeholders, and a fresh start when she repeats the same wrong program.
5. The animations of the owner's video (all except numbers 3, 9 and 10) as shared parts, used in every screen where they fit.
6. One clean set of line icons instead of the mixed emoji signs, and a living face that shows her state.
7. Her own page "Gen": what she does and why, her needs, thoughts, switches, abilities, exams and growth.
8. She works on her own at any time down to 20 % battery, writes first when she has something, and can be answered from the notice.
9. The app starts in English. German appears only when the owner chooses it.
10. When Gen is not sure about a fact she says so, looks it up by herself, tells plainly whether her first answer was right or wrong, and keeps the right fact with its source.
11. Copies of my memory: one window makes, checks and brings back copies; a daily copy goes to the memory card, opens on another phone with the passphrase, and can also go to a folder of your own that stays after an uninstall.
12. Memory card: a new window shows the free room and what lies where, and moves the big files with real progress.
13. New start and lock screen: her living face, a button to show the passphrase, the language choice, and an earlier memory can be brought back from the card at once.
14. Plugins: one window shows everything Gen can load (language model, memory model, eyes, ears, picture models, books, programming languages); a load goes on in the background, waits for Wi-Fi and goes on after a break, and she still answers meanwhile.
15. New workshop page: Gen shows every step from the request to the tested program, and she presses the buttons of a new app before she saves it.
16. Twelve more programming languages: Python, TypeScript, SQL, Java, C, C++, C#, Go, PHP, Rust, Dart and Lua really run on the phone.
17. Ears: speech in sounds, videos and dictation becomes text with times, without the internet.
18. Offline knowledge: Wikipedia and other books lie on the memory card, and Gen answers from them with page and book.
19. Exact live data for weather, rates, holidays, football, news, food and earthquakes, asked directly at the source.
20. Newer and safer model engine: she keeps more of a long chat, reads less twice, and the first answer comes much sooner after opening.
21. A new large language model (Qwen3 4B 2507) that is better at programs.
22. New search in her whole memory: she finds notes, reports and pages faster and by meaning, without a switch.
23. New pages Memory and Settings, every window behind them speaks as "I", and the back arrow goes one step at a time.
24. Language and look change at once, and a typed text is never lost.
25. Many repairs from the full check: tables, photos that stood on their side, music that takes turns with other apps, notices that open the right place, a smaller database.
26. Licence pages for the models, icons, books and languages.
27. The + button opens a sheet with 15 tiles in three groups, all seen without scrolling; new is the camera: Gen looks at a photo you take now.
28. Every field in a window has a clear frame, and nothing touches the edge.
29. Exact answers without a model and without the internet: days, dates, feasts, ages, birthdays from the owner's notes, time zones, units, money, number systems, text tools and school math with a check line.
30. A calculator checks every sum while Gen writes, and a wrong result is corrected before anybody sees it.
31. "Answer details" is a clear window: where the answer comes from, when, how long it took, how sure Gen is and what was corrected.
32. Gen reads math signs aloud as words.
33. Her programs in JavaScript are read before they run (parser acorn): a loop that never ends stops after 4 seconds and names its line instead of blocking the test for minutes, an error names its line and shows it, and before she corrects a wrong program she looks at the value that every line really gave.
34. Ready building blocks for her apps: sounds and tones (ZzFX), confetti (canvas-confetti), falling and bouncing things (matter-js) and charts. She is told only what fits the request, and the app holds only what it calls. A page that nobody sees makes no sound while she tests it.
35. Programs are shown in colours, in the chat and in every window, for all the languages she writes.
36. All windows behind Settings are new: voice, updates, status, learning from the screen, thinking and online help, body check, advanced. Every row says what it does and what is set now, a choice counts at once, and what cannot be taken back is held.
37. The Update Center has one button that looks for the new version, loads it and installs it. All messages about updates, keys and voice are in plain words, in both languages.
38. Repaired: the key for updates from source files was refused although it was right, because the repository is public now.
39. Gen reads documents: PDF, Word, Excel, PowerPoint, OpenDocument, e-books, mails and web pages (+ → Document, or "Share"/"Open with"). She answers with the page beside it, shows what to do until when, and compares two versions. Scans need the plugin "Reading glasses" (1.4 GB).
40. Gen leads a team (Gen → My team): a second AI on the phone gives a second opinion without seeing her answer, all take the same exam, and once a week she looks for better models. Only the owner adds, exchanges or removes a model.
41. A translator without the internet: "translate … into Turkish" with Hy-MT3 (1.3 GB), 100 languages.
42. Media tools are one new window: change a picture with a live preview, take a picture out of a video, even out a sound, read the facts of a file.
43. The bell counts only what she wrote and news about updates. Websites that refused her stand in one list with the reason in plain words. "Search the internet" has one switch.
44. The last old windows (games, new document, new video, passwords, picture model, research question) have the new look and both languages, and notes under an answer are in plain words.
45. All plugins stand on one screen without scrolling, and the sign at the end says what is loaded.
46. The Discord bot has a new window: a switch, the invitation, the code for the music control, the token and six steps.
47. Notices on the phone use the name Gen, and the state of an online build is in plain words.
48. When she compares things from web pages ("Which bridge is the highest?"), she no longer takes a length for a height, and she looks up the right figure by herself.
49. Personal questions ("How are you today?", "What did I tell you yesterday?") never start a web search, and she understands many more ways to ask them, in both languages.
50. A function in her app that is still empty gets its sound or its confetti by itself, and a sound file that cannot be there gets a ready sound.
51. She tries her apps out like a person: she taps everything twice, notices a button that does nothing and a value that is never set, repairs it, and tells you honestly what is left.
52. She notices a chart that stays empty and a "NaN" in her apps, and she repairs small slips by herself: a script that runs too early, a missing name of a button, a constant that changes.
53. Her small apps fit the phone: words are readable, nothing lies beside the screen, a finger hits the right place in a picture that is shown smaller, a game that only knows keys gets arrow buttons, and answers that never appear are noticed.
54. The photo of the camera tile is really gone when its window closes.
55. She repairs more slips of her small apps by herself: a function that is named but never called, an invisible layer that catches every tap, cards that are only a line, a ground painted over the falling balls, a drawing that nobody can see.
56. Cards or answers that she makes and forgets to put into the page go into their place by themselves, sounds work also when her own names hide them, and the numbers above the bars of a chart are complete.
57. A field or a button that the script of her app needs and that the page never got is added by her code, in front of the button that needs it. She adds nothing when a part that is there could be meant.
58. A new test opens memories that Gen77 really wrote, and the backups that Gen77 made of them: every row must still be there. It guards the owner's data in every later update.
59. The offline books were tried with the real files: every page is read now, a programming manual opens for its language, a travel guide names the way and the sights, a repair guide gives every step in its order, a cook book gives the whole recipe, and a book about something else stays silent.
60. Live data was tried with the real services: a product is found by the number under its bar code, a closed search by name is said honestly together with the way that is open, postal codes no longer lead to another country, and "this week" on a Sunday shows the next seven days.
61. A repair guide and a recipe out of a book are shown complete, with every step in its order and without a model in between, other recipes and guides that fit are named below, and the dictionary knows the forms of verbs, syllables and abbreviations.
62. Short talk such as "Weiter", "Go on" or "Answer in English" never opens a book, a name alone needs a page that is called exactly like it, and names such as "Cold War" count whole.
63. A follow-up question such as "How much does it cost?" or "Und im Winter?" stays in the talk with her model, which sees the book answer before it; only a question that names its own thing goes to a book (tried with real messages of other people).
64. If a page of a book does not fit, she answers by herself. She no longer writes "The provided pages do not address this".

## Update 77 — released (Gen77)
1. Programming workshop: she writes a program, runs its tests in the sealed box, reads what failed and fixes it herself, up to four rounds; saved only when every test passes.
2. The owner can give his own examples (input => output) as fixed tests.
3. Mini apps: one HTML page with its own interface, opened once in the sealed box; script errors go back to her for repair.
4. "Change it…" rewrites a saved program or app by a wish and keeps the old version; "Show the code" with copy.
5. "Own tool" on the Create tab became "Program"; new tile "Mini app"; chat: "make a program/app …".

## Update 76 — released (Gen76)
1. Projects of her own: she plans a subject in 3 to 5 questions, studies them as learning goals and writes the result from her step reports.
2. Up to five topics of her own a day (before: one), and up to 60 searches of her own a day (before: 27).
3. Ideas for herself: at most one a day, a suggestion the owner can copy; it changes nothing by itself.
4. Daily report, put together from her log once a day; the morning line opens it.
5. Window "Her own work" in Settings: switches, current project, finished projects, daily reports, ideas.
6. Work while Gen is closed: owner switch, about once an hour, only while charging and on Wi-Fi, with a notice and Stop.

## Update 75 — released (Gen75)
1. Light reading: research fetches pages as text only (no pictures, styles, scripts, video); her browser engine starts only when a page needs it.
2. The model stays loaded during light research, leaves memory after three idle minutes after every job, and a fresh context is sized to the job.

## Update 74 — released (Gen74)
1. Learning goals in the owner's own words: several at once from the chat ("Goal: …"), the plus menu or the goals window; up to 60 open goals.
2. Freer research: five searches per task and four per study, up to 14 pages read per run, the best six picked for the answer, a third search site.
3. Public https links are allowed in tasks and learning goals; she opens the named pages first.
4. Research library: every page she reads is kept (up to 1,200) and fitting ones join later research; a screen shows and clears it.
5. Thumbs work on web answers and reports; the summary gets a further try when memory is short.

## Update 73 — released (Gen73)
1. Discord bot: Gen answers slash commands on the owner's servers with the owner's own bot token (sealed in the Keystore), only while the switch is on, with a notice and Stop.
2. /music: everybody sees the running song and the queue of Gen's player; play, pause and skip are for the owner after a one-try code from the app.
3. /chess: a picture of the board with Gen's own pieces and a control pad (eight arrows, pick, next, cancel, resign) against Gen at a chosen Elo or a friend on the server.
4. /tictactoe: 3×3 to 5×5 with buttons, against Gen (easy, medium, hard) or a friend on the server.
5. Self-study: the owner can allow up to 27 searches of her own per day instead of 6.
6. Self-study also runs while Gen is in the background (password protection off), with a notice and Stop; swiping Gen away ends it.
7. Later: music into a Discord voice channel, chat with Gen on Discord.

## Update 72 — released (Gen72)
1. Who I am: her own short page about her interests, opinions and way of working; she rewrites it after she studied something, the owner can read, edit, clear and switch it off; it is character and never a rule or permission.
2. Topics of her own: with self-study on and nothing open she sets herself one public learning goal a day (switch), checked like every goal and shown in the diary.
3. Morning line: once a day she says in the chat what she did by herself since yesterday.

## Update 71 — released (Gen71)
1. Phone bars: every page of the browser, the files list, the picture view and the video and sound players keeps clear of the navigation keys, the status bar and the camera cut-out, so no key lies behind them.
2. Look first: a tapped download of a video, sound or picture opens in the player or picture view, and its download key saves it; other files still ask.
3. Largest picture: a picture is shown and saved in the largest size the website really has (the likely original address is checked first).
4. Drawn keys: the browser, the files list, the players and the gallery use drawn signs instead of symbol characters and emoji.
5. New chat: its key carries the pen of the chess name key.
7. Download icons: a link that shows a download icon (icon font, SVG sign or picture named download) counts like the word "download" on pages that play a video or sound.
6. 4K key: the picture view sharpens a website picture 2× or 4× (up to 4096 pixels a side) with the Real-ESRGAN module of the Create studio; the result is saved like any download (Pictures/GENESIS/Web).

## Update 70 — released (Gen70)
1. Chess with a friend: on the start page the opponent is Gen or a friend on this phone; both sides are moved by hand, White at the bottom, and such games are not counted.
2. Tic Tac Toe: a new game against Gen (easy, medium, hard) or a friend, on 3×3, 4×4 and 5×5 boards, with a kept score.
3. Downloads: a website's own "Download" links are listed under Files, and tapping a site's download button saves a video, sound or picture at once.

## Update 69 — released (Gen69)
1. Music look: drawn signs instead of emoji, albums as a grid of covers, coloured frames for songs without a cover, a time line in the small player, and a large player that takes on the cover's colour.
2. Play next: holding a song (or its three dots) offers "Play next"; each further song is put behind those already waiting.
3. Up next: its own page shows the running song and what follows; songs can be played at once or taken out, and the list can be saved as a playlist.
4. Playlists: a new tab with Favourites and the owner's own lists (new, add songs, rename, delete); the music files are never touched.

## Update 68 — released (Gen68)
1. Music: a new entry in the + menu plays the phone's own music files, with Songs, Albums, Artists, Favourites and search.
2. Music player: cover, time bar, previous/play/next, shuffle, repeat (all or one), sleep timer and the "Up next" list.
3. Music in the background: it keeps playing with the screen off, with keys in the notice and on the lock screen; it pauses for calls and when headphones are pulled out.
4. YouTube: the button now opens the real YouTube app (no bar of Gen on top; the phone's back key leads back).

## Update 67 — released (Gen67)
1. Updates: the small "Updates" list closes for good when the Update Center is opened.
2. Chess: the board really shrinks when the extra rows appear after a game (its old size was remembered), so the bottom buttons are whole; the step buttons are taller.
3. Gallery: a new entry in the + menu shows the phone's pictures and videos as a grid (All, Pictures, Videos, Albums), opens them full screen with zoom and swipe, plays videos in her player, and offers Share, Details and "Ask Gen".
4. Phone folders: a new entry in the + menu opens the phone's own file app.
5. YouTube: a new entry in the + menu, with the red play sign, opens YouTube in a tab of the phone's browser on top of Gen, so the owner's own account works; nothing is downloaded from it and its ads stay.

## Update 66 — released (Gen66)
1. Chess: the board takes exactly the room that is left, so the bottom buttons never slide off the screen.

## Update 65 — released (Gen65)
1. Updates: after "Check for updates" the update window comes back and shows the result.

## Update 64 — released (Gen64)
1. Chess: captured pieces are shown as plain chess icons (style B), not as the chosen piece set.
2. Chess: the clean-game rule (take-back or hint = not counted) stands in the rules; the note and the score are gone from the game screen.
3. Chess: the moves stand in one line you move sideways; after a game a tap on a move shows it.
4. Chess: in-game buttons with the icon above the word, plus buttons for the first and the last move.
7. Chess: one new look for all chess pages: violet background with glow, glass cards, gold for Play and Rematch, player bars, start page in cards, achievements with ring, filters and bars.
6. Chess: the small boards in the board and piece selection no longer show thin lines at their corners.
5. Chess: the opening above the board comes from the full open table (3,865 names), also when reached by another order of moves.

## Update 63 — released (Gen63)
1. Chess: a finished or old game plays back like a video (play/pause, a bar, speeds 0.25× to 3×).
2. Chess: a profile picture, taken with the camera app or chosen from storage; it stays on the phone. You cut it yourself (move, zoom) inside a circle. With password protection on, chess stays open meanwhile.
3. Chess: the Elo stands beside the name; the pen is ✒️.
4. Chess: a volume slider for the chess sounds.
5. Chess: icons 🪓 Attacker, 🗃️ Last games, 🏅 Achievements; the four tiles in capital letters.

## Update 62 — released (Gen62)
1. Chess: Classic is the first board and the default of a new installation; its squares are whiter and darker.
2. Chess: taken pieces are always plain white and plain black, on a lighter band; the move list has the same band.
3. Chess: the result card says "You won!" instead of the name.
4. Chess: the promotion window is a list with the chosen piece in its colour in front of each word.
5. Chess: the rules page explains everything on 20 pages, 14 of them with a picture (moves as dots, special moves as arrows).
6. Chess: every achievement has a medal with its own picture; the ring shows bronze, silver, gold or diamond.
7. Chess: the playing screen has the Dusk background (violet to dark blue) with light bands.
8. Chess: the phone's back key no longer ends a running match; elsewhere it goes one step back.
9. Chess: the name is a card with a letter; its window has a counter, a clear button and saves with Done.
10. Chess puzzles: buttons Previous, No., Next and Hint, Solution, Menu; nicer lines above and below the board.
11. Chess: the random spin is gone; a board is chosen with Select, and the chosen one shows Selected.

## Update 61 — released (Gen61)
1. Chess: two more boards, Ruby (red) and Classic (black and white); the pieces match them too.
2. Chess: in the board strip the one in the middle is big and its neighbours small; they grow while scrolling.
3. Chess: no button lies under the phone's status or navigation bar any more.
4. Chess: pieces always move smoothly; the speed buttons and the vibration (with its permission) are gone.
5. Chess: the piece preview follows the chosen board with original colours too.
6. Chess: sides are called Attacker (White), Defender (Black) and Random, each with an icon.
7. Chess: tidier start page — Play first, four tiles with icons, buttons only as wide as their words, icons on the game buttons.
8. Games menu: a place for Tic Tac Toe (says it comes later; the game is not built yet).

## Update 60 — released (Gen60)
1. Chess: 1,500 puzzles (mate in 1, mate in 2, win material), made by her own engine and checked by the rules; no timer, any puzzle at any time.
2. Chess: 250 achievements from very easy to very hard, each with a short name and one sentence, counted from the games themselves.
3. Chess: a page with all achievements, progress and the owner's numbers.
4. Chess: the owner's Elo as an estimate that rises and falls with counted games.
5. Chess: her strength is set as an Elo number on a slider (200 to 1500, steps of 50) instead of five level buttons.
6. Fix: menus no longer pop back up after a choice did its work (file picker, style, rename, delete).
7. Fix: the board-colour and piece-set strips reach every item and keep the saved choice.
8. Fix: looking at an old game can no longer replace the running game; back leads to the list.
9. Fix: taken pieces are counted from real captures; a promoted pawn is not shown as taken.
10. Fix: a real short vibration (new normal permission VIBRATE) and move sounds a phone speaker can play.
11. Fix: the "Mistakes" button walks through all weak moves; a long name fits on the result card; the start page returns where it was left.

## Update 59 — released (Gen59)
1. Chess: pieces slide to their square (Jump / Fast / Smooth).
2. Chess: a piece can be dragged with the finger, and tap-tap still works; no confirm step.
3. Chess: light vibration on moves, stronger on capture and check (can be turned off).
4. Chess: taken pieces in two thin rows, as one-colour shapes in two tones from the board colour, no numbers.
5. Chess: castling also from the rook; castling, en passant and promotion are marked in gold.
6. Chess: she plays about 60 named openings for variety, and the opening's name is shown.
7. Chess: result card at the end, with confetti when the owner wins.
8. Chess: Analysis after a game — accuracy in %, a label per move, a clear explanation of weak moves and the better move.
9. Chess: the last 20 finished games are kept and can be opened and analysed again.
10. Chess: a player name (up to 16 letters), shown beside the board and on the result card.

## Update 58 — released (Gen58)
1. Chess against Gen, fully offline: complete rules (castling, en passant, promotion, check, mate, stalemate, all draw rules).
2. Start page: play White, Black or Random, and choose her strength (five levels for now).
3. Twelve board colours, chosen with a swipe strip and a Spin button; the last colour is kept.
4. Four piece sets from the owner's pictures (Heraldry, Space, Forest, Royal); their colours fit every board, or show in their original colours.
5. Rules page with every piece and the special moves.
6. Sounds for move, capture, check and the end of a game (can be turned off).
7. Take back, hint, move list, score per level; after a game: Rematch and a look back through the moves.
8. The game is kept on the phone; open it from + → Games → Chess, Create → Chess, or by writing "play chess".
9. + menu: new entry Games (chess first, more later); "Give her a task" removed because the task list does the same.
10. Windows everywhere: Back, Close or Cancel goes one step back; the phone's back arrow closes all windows and returns to the chat.
11. Chess: the board is as big as the screen allows, with only a thin gap to the edges.
