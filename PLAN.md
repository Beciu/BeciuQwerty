# Tasta — plan

A FOSS Android keyboard in the spirit of Gboard, QWERTY, tuned for Romanian.
Base: **HeliBoard 4.3-beta2** (GPL-3.0; fork of OpenBoard ← AOSP LatinIME, the same
open engine Gboard grew out of). Everything here stays GPL-3.0, credits kept.

## Why HeliBoard as the base
- AOSP native decoder (C++): proximity + language model, ngrams, user history — the
  strongest open autocorrect engine available. FlorisBoard's is much weaker.
- Already has most Gboard features: clipboard history, emoji (+search), one-handed,
  split, floating, number row, themes, multilingual typing, incognito, toolbar.
- Gboard itself is closed source: its model and Tenor integration can't be copied.

## Facts that shaped the plan
- **Tenor's public API was shut down on 30 June 2026** (keys stopped 13 Jan 2026).
  Only Google's own apps still get Tenor. So: GIFs come from **KLIPY** (free, Tenor-v2
  compatible API at `api.klipy.com/v2`, made as the Tenor replacement) with **GIPHY**
  v2 as an alternative. One client speaks the Tenor v2 protocol to all of them; Tenor itself
  (`tenor.googleapis.com/v2`) stays selectable for anyone with a key Google still honours
  (checked 2026-12-13: v2 still validates keys, v1 answers "discontinued").
  KLIPY rule: the search box must say "Search KLIPY".
- Bundled `main_ro.dict` comes from news/web text, **has no word pairs**, and ranks
  `eu` (f=111) above `e` (f=88). In spoken Romanian (OpenSubtitles) `e` is the 7th most
  common word (4.4 M), `eu` the 33rd (1.5 M). That plus an autocorrect rule that ignores
  whether the typed word is valid for 1-letter words is the "e → eu" bug.

## Features

### 1. Romanian autocorrect that respects what you type (P0)
- **Valid words are kept.** If the typed word is in the dictionary (main, user, history,
  contacts), autocorrect does not replace it with a different word. Only exception: the
  same letters with diacritics (`sa` → `să`, `si` → `și`), and only when the context
  (word pairs) clearly prefers it. Setting: *Text correction → Keep valid words* (on).
- **Single letters are never autocorrected** into other words (`e`, `o`, `a`, `i`).
- **New Romanian dictionary** `main_ro.dict`: the existing 1.1 M-word list re-weighted
  with OpenSubtitles frequencies (conversation), plus ~word pairs counted from 30 M
  subtitle lines (only sources written with diacritics), cedilla ş/ţ → comma ș/ț,
  common hyphen forms (`într-o`, `s-a`, `n-am`, `dă-mi`) added.

### 2. Words you keep undoing stop being corrected (P0)
- Every time an autocorrection is undone (backspace right after it, or the ↶ chip in the
  suggestion bar), Tasta counts it for the **typed** word. One undo keeps the typed word
  for the session; after **N undos (default 3)** it is kept for good: never autocorrected.
  The word it was corrected to stays available ("tik" stays, "țin" is still suggested).
  Until 1.0.2 the corrected word was excluded instead; those entries are moved to the
  kept list on update.
- Settings → Text correction → **Kept and excluded words**: kept words (with what they
  were corrected to, "correct again"), words close to the threshold, excluded words
  ("added by you", "removed from the suggestion bar", allow again, add by hand),
  threshold slider, on/off switch.
- Long-press → bin on a suggestion (existing HeliBoard feature) excludes the word.

### 3. GIFs and stickers that paste into apps (P0)
- Toolbar key **GIF** (default in the toolbar) opens a GIF panel in place of the keys:
  search box ("Search KLIPY"), tabs Recent / Trending / Stickers / Favourites, category
  chips, 2-column staggered grid, animated previews (small webp/gif), infinite scroll.
- Typing in the search box uses Tasta's own keys (Gboard style): while the search box is
  focused, letters go to the box, not to the app.
- **Sending**: download the GIF to the cache → `FileProvider` URI →
  `InputConnectionCompat.commitContent` (Commit Content API) with `image/gif`
  (or `image/webp`/`image/png` for stickers). Works where the app declares support:
  WhatsApp, Telegram, Signal, X/Twitter, Discord, Instagram DMs, Messages, Slack, Element…
- **Fallbacks** when the app doesn't take images (e.g. TeamSpeak, some games):
  per-setting order — (a) paste the GIF's link (Discord/Element/TeamSpeak embed links),
  (b) copy the image to the clipboard so a long-press → Paste works, (c) Android share
  sheet. A small toast says what happened.
- Long-press a GIF: add to favourites / copy link / share.
- Privacy: HeliBoard has no INTERNET permission; Tasta adds it **only** for the GIF
  panel. No request is made unless the panel is opened. API key entered in Settings
  (KLIPY free key; GIPHY optional). Provider + content rating in Settings → GIFs.

### 4. Gboard-like extras (P1)
- **Free (open source) glide typing**, no closed `libjni_latinimegoogle.so`: own
  SHARK2-style decoder (`latin/tasta/glide/TastaGlide.kt`) over the main dictionary's
  top 160k words, used when the closed library is absent. Done: 38/40 Romanian words
  on the emulator.
- Toolbar defaults like Gboard: GIF, emoji, clipboard, one-handed, floating, settings.
- Romanian popups on QWERTY: ă â î ș ț on a/i/s/t long-press, comma-below forms.
- Number row on by default, key-press popup, haptics as Gboard.

### 5. Later (P2, only if time allows)
- Emoji search dictionary for Romanian; translate panel (needs an online service);
  text-editing panel exists already (toolbar keys).

## Build & test
- Build container `tasta-build` (image `opentb-android-build`, NDK 28.0.13004108),
  source mounted at `/src`, copied to `/b` inside for speed.
- Emulator: `opentb-emu` (Android 16, AVD a16). Tests: install, enable IME, type
  Romanian sentences (`e bine`, `sa vin`, `ce faci`), check autocorrect decisions,
  revert 3× → excluded, GIF panel with a test receiver app (logs the commitContent URI
  and MIME) and a fallback app.
- App id `ro.tasta.keyboard`, name **Tasta**.
