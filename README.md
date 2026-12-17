# BeciuQwerty

An open source QWERTY keyboard for Android, made for people who type a lot in Romanian. It starts from [HeliBoard](https://github.com/Helium314/HeliBoard) and adds the Gboard features it was missing.

## What it adds to HeliBoard

### Autocorrect leaves real words alone

If you type a word that is in the dictionary, the keyboard does not swap it for a different word. Type "e", press space, and it stays "e" instead of turning into "eu". A single letter is never changed into another word.

The keyboard still adds missing diacritics, such as "sa" → "să" or "si" → "și", but only when the sentence makes it clear that this is what you meant.

The setting is called *Keep real words as typed*, under Settings → Text correction.

### Romanian and English in the same message

The Romanian keyboard also knows English, like Gboard with both languages selected. You can switch language in the middle of a sentence ("am un meeting la 3, vorbim după") without changing keyboards: words from both languages are suggested and corrected. English replacements such as "im" → "I'm" apply only while you are typing English, so a Romanian "il" becomes "îl", not "I'll". You can change this under Settings → Languages & Layouts → Română → Languages with dictionaries.

You don't need to type diacritics. The keyboard adds them when it is sure ("sa vin si eu maine" → "să vin și eu mâine") and leaves the word as you typed it when it isn't. It doesn't add capitals you didn't type either: "you" doesn't become "You", and "cnd" doesn't become "CND".

### A new Romanian dictionary

The dictionary has the same words as HeliBoard's, but the frequencies come from Romanian subtitles (OpenSubtitles), so the words people use in everyday speech rank higher in suggestions. It also has word pairs, which help the keyboard guess the next word. Hyphenated forms ("într-o", "s-a", "n-am") are included, and the old cedilla letters ş and ţ were replaced with the correct comma-below ș and ț.

### Words you keep undoing stop being corrected

When the keyboard corrects a word, you can undo it: press backspace right after, or tap your word (shown with ↶) in the suggestion bar. From then on, that word is left as you typed it until the keyboard restarts. After 3 undos it is kept for good. For example, if "tik" keeps turning into "țin", undo it three times and "tik" stays "tik". "țin" is still suggested for other words.

Words you never want suggested can be excluded: touch and hold one in the suggestion bar, then the bin. You can still type an excluded word yourself.

Both lists are under Settings → Text correction → Kept and excluded words. There you can:

- see which words are kept, and what they were corrected to;
- let autocorrect change a kept word again;
- exclude a word by hand, or allow an excluded word again;
- choose how many undos it takes to keep a word.

### GIFs and stickers sent straight into the app

The GIF button in the toolbar opens a panel with search, recent and trending GIFs, stickers and favourites. You type the search with the keyboard's own keys, as in Gboard.

When you tap a GIF, the keyboard sends it into the open app as an image, if the app accepts images from keyboards. If it doesn't, the keyboard either sends the GIF's link or copies it so you can paste it. You pick which one under Settings → GIFs and stickers. Discord, Element, TeamSpeak, Steam, Revolt and Guilded always get the link in that case, because they show links as GIFs.

Gboard still gets its GIFs from Tenor, but through access that Google gives only to its own apps. Tenor's public API closed on 30 June 2026, so this keyboard uses [KLIPY](https://klipy.com), which speaks the same protocol and was made as Tenor's replacement. You can also choose GIPHY, or Tenor if you have an older key that still works. You need a free API key:

1. Create an account at [partner.klipy.com](https://partner.klipy.com).
2. Add a platform and copy its API key.
3. Open Settings → GIFs and stickers → KLIPY API key and paste the key.

The GIF panel is the only part of the keyboard that uses the internet. Without a key, it shows only your recent GIFs and favourites.

### Open source glide typing

You can type by sliding your finger across the letters without the closed Google library that HeliBoard needs for this. The decoder was written from scratch and uses the words in the main dictionary. Turn it on under Settings → Gesture Typing.

## Install

1. Download the APK from [Releases](../../releases/latest).
2. Open it on your phone and allow installs from that source if the phone asks.
3. Open the BeciuQwerty app and follow the steps: enable the keyboard, then pick it as your default keyboard.

Everything else comes from HeliBoard: clipboard history, emoji search, one-handed mode, floating keyboard, number row, themes and more.

## What was tested

All tests ran on an Android 16 emulator. Nothing has been tested on a real phone yet.

- Autocorrect: "e" stays "e"; "tik" corrected to "ții" shows ↶ tik, one tap brings "tik" back and keeps it, and the word appears under Kept and excluded words.
- Romanian and English together: "sa vin si eu maine la meeting, im sure it will be fine" becomes "Să vin și eu mâine la meeting, I'm sure it will be fine".

Autocorrect was also measured with a typing test (see [COMPARISON.md](COMPARISON.md#how-autocorrect-was-measured)). The keyboard had Romanian and English on, messages were typed without diacritics, and none of these sentences were used for tuning. 1.0.2 is the previous version.

| Messages | Measure | 1.0.2 | Now |
|---|---|---|---|
| Romanian and English mixed, with typos | words right | 87.3% | 93.5% |
| | typos fixed | 60% | 79% |
| Romanian and English mixed, typed perfectly | correct words changed by mistake | 63 of 1458 | 15 of 1458 |
| Romanian only, with typos | words right | 91.3% | 91.3% |
| English only, with typos | words right | 89.0% | 95.8% |
| | correct words changed by mistake | 83 of 1203 | 13 of 1203 |
- GIFs in Element and Element X: the GIF arrived in the chat as an animated image (`image/gif`) on a local Matrix server. Element shows a preview first; Element X sends it right away.
- GIFs in other fields: link sent into a text-only field, search, stickers.
- Glide typing: 38 of 40 Romanian words recognised correctly.

The GIF tests used a local test server instead of KLIPY. WhatsApp, Instagram, Discord and TeamSpeak were not tested because they need accounts. How they behave depends on what each app accepts.

## Build

You need the Android SDK and NDK. It builds like any Gradle project:

```sh
./gradlew assembleRelease
```

`tools/build-in-docker.sh` builds it inside a Docker container that already has the SDK.

## License and credits

The code is GPL-3.0, like HeliBoard. See [LICENSE](LICENSE).

The keyboard is based on [HeliBoard](https://github.com/Helium314/HeliBoard), which is based on [OpenBoard](https://github.com/openboard-team/openboard) and the AOSP keyboard. The AOSP code is Apache 2.0 ([LICENSE-Apache-2.0](LICENSE-Apache-2.0)). The BeciuQwerty icon (a key with a Q and the breve of ă) was made for this project and is GPL-3.0 like the code. Some HeliBoard images are CC BY-SA 4.0 ([LICENSE-CC-BY-SA-4.0](LICENSE-CC-BY-SA-4.0)). The Romanian word frequencies come from the OpenSubtitles corpus. The emoji dictionaries (emoji_ro, emoji_en) come from [HeliBoard's dictionary repository](https://codeberg.org/Helium314/aosp-dictionaries) and are built from Unicode CLDR data (Unicode License v3) and Signal's emoji search data (AGPL-3.0).
