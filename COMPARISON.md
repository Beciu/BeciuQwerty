# BeciuQwerty compared with the big keyboards

What Gboard, Microsoft SwiftKey, Samsung Keyboard, iOS and FUTO Keyboard do, and where BeciuQwerty stands. "HeliBoard" means the feature came with the base keyboard.

## Autocorrect and suggestions

| Feature | Others | BeciuQwerty |
|---|---|---|
| Autocorrect in every text field | Gboard and SwiftKey correct in search boxes and chat fields even when the app does not ask for it | Yes, on by default. Email, web address and password fields are never corrected |
| Undo a correction | Backspace right after (Gboard, SwiftKey). iOS also lets you tap the word to get yours back | Backspace right after, **or** tap your typed word in the suggestion bar (shown with ↶) |
| Learn from undos | Gboard learns from them, but you can't see or edit what it learned | One undo keeps your typed word for the rest of the session. After three undos it is never corrected again, and the word it was changed to is still suggested elsewhere. The list is in Settings, where you can see and edit it |
| Real words left alone | Gboard and SwiftKey can change a real word when they think another one fits better | Never changes a dictionary word into a different word |
| Romanian diacritics | Gboard adds them | Adds them only when the previous word makes it clear: "familia sa" stays, "ca sa" → "ca să" |
| Romanian articles (casa / casă) | No special handling known | Left alone unless the previous word decides |
| Capitals you didn't type | Not described publicly | Never added: "you" stays "you", "cnd" doesn't become "CND" |
| Names | Gboard learns contacts | A word you capitalize yourself is not respelled (Hans, Ziri). A capitalized word mid-sentence needs a clearly better match before it is corrected |
| Typo shapes | Not described publicly | A doubled letter (cuu → cu) and two swapped letters (ovr → vor) are recognised and preferred |
| Diacritics you typed | Not described publicly | Kept: "câd" → "când", never "cad" |
| Next-word prediction | All | Yes, from Romanian word pairs (OpenSubtitles) |
| Emoji suggestions while typing | Gboard, SwiftKey, Samsung | Yes, Romanian and English emoji dictionaries are built in |
| Learning that leaves the phone | Gboard (federated learning), SwiftKey (account sync) | None. Everything stays on the phone |

## Typing

| Feature | Others | BeciuQwerty |
|---|---|---|
| Glide typing | All | Yes, with an open source decoder (no closed Google library) |
| Several languages at once | Gboard, SwiftKey (up to 5) | Yes. The Romanian keyboard types English too by default, tuned for switching inside a sentence |
| Clipboard history, one-handed, floating keyboard, number row, themes | All | Yes (HeliBoard) |
| Text shortcuts | Samsung, iOS | Yes (personal dictionary shortcuts, HeliBoard) |

## Media

| Feature | Others | BeciuQwerty |
|---|---|---|
| GIF search | Gboard (Tenor), SwiftKey (Tenor), Samsung (GIPHY) | KLIPY, GIPHY or Tenor, with your own free key |
| GIF into apps that don't take images | Gboard copies a link | Sends the link, copies it, or shares it: your choice per setting |
| Stickers | Gboard, Samsung | Yes, from the GIF provider |

## Not in BeciuQwerty

- **Voice typing.** Gboard and SwiftKey send audio to their servers; FUTO runs it on the phone. BeciuQwerty can open a voice input app you have installed, but has none of its own.
- **Translate panel.** Gboard and SwiftKey need an online service for it.
- **AI rewrite or proofread.** Gboard (on Pixel) and Samsung (Galaxy AI) send text to an online model.

These all need either an online service or a large on-phone model. The keyboard uses the internet only for the GIF panel.

## How autocorrect was measured

A test inside the keyboard's debug build types real sentences through the same code path as a finger on the screen. The sentences come from [Tatoeba](https://tatoeba.org) (CC BY 2.0 FR), 400 per language for tuning and 400 different ones for the final measurement. For mixed typing there are also 208 handwritten chat messages that switch between Romanian and English; half were used for tuning and half for the final measurement, each set topped up with 100 Tatoeba sentences. Each letter is a touch point placed randomly around the key's centre, like a thumb that sometimes lands on the next key. Sometimes a letter is skipped, doubled or swapped with the next one. The same random seed gives the same touches, so two builds type exactly the same thing.

For each word the test records what was typed, what the keyboard committed and what it suggested. "Clean" runs tap every key in the centre and count how often a correct word is changed. Results are in the README.

The emulator, the build and the test all run in Docker (`tasta-build` and an Android 16 emulator container).
