# ReadStreak
## Screenshots

<p float="left">
  <img src="screenshots/today.png" width="200" />
  <img src="screenshots/reader.png" width="200" />
  <img src="screenshots/recap.png" width="200" />
  <img src="screenshots/profile.png" width="200" />
</p>

A local-first Android app that turns your PDF library into a reading habit.

Duolingo-style streaks, a 10-minute daily goal, gentle reminders, and a **welcome-back recap** that summarizes what you've already read — all on your device, no account, no network required.

## Why

Most people have PDFs on their phone that they never finish. The two things that stop people reading are:

1. **Forgetting where they were** — re-entry friction.
2. **No habit loop** — nothing reminds them, nothing tracks progress.

ReadStreak solves both: pick a book, read for 10 minutes a day, keep a streak. If you vanish for a few days, the app shows a 5-bullet recap of what you've already read so you can pick up where you left off.

## Features

- 📥 **Import PDFs** from your file manager (Storage Access Framework)
- 📑 **Auto chapter detection** from the PDF's table of contents, editable
- 📖 **Reader** with tap-to-flip pages
- ⏱ **10-minute daily goal** (adjustable 5–30 min)
- 🔥 **Daily streak** with one freeze per week
- 🔔 **One gentle reminder** per day at your chosen time (quiet hours 22:00–08:00)
- 📊 **Weekly bar chart** and **profile stats**
- ✨ **Welcome-back recap** after 2+ days away — 5 bullet points, on-device, spoiler-free
- 🏷 **Focus book** — one priority book, switchable
- 📴 **Fully offline** for v0.1
- - ✍️ **Text selection & multi-color highlights** with tap-and-drag
- 📝 **Hidden notes attached to text** (tap underlined text to view/edit)
- 🔤 **Draggable transparent text boxes** over pages (for labeling figures)
- 🖊️ **Finger-friendly pen mode** with 4 colors, thin/thick, undo & clear page
- 📖 **Offline dictionary** — select a word and tap DEFINE
- 📑 **Annotations sheet** per book (highlights, notes, boxes, drawings)

## Design principles

- **Local-first** — your PDFs, progress, and stats stay on your device
- **No account** — nothing to sign up for
- **No network required** — recaps are generated on-device
- **Open source** — MIT license

## Stack

- Kotlin + Jetpack Compose
- Room (SQLite) for local storage
- `PdfRenderer` for page rendering (built into Android)
- `pdfbox-android` for text & TOC extraction
- WorkManager for the daily reminder
- Pure-Kotlin extractive summarizer (TF-weighted, no models)

## Requirements

- Android 8.0+ (API 26)
- Text-based PDFs for recaps (scanned PDFs render but can't be summarized — OCR is planned)

## Install

Build from source with Android Studio (Hedgehog or later):

```bash
git clone https://github.com/Yudsuf13/readstreak.git
cd readstreak
# Open in Android Studio → Run ▶
