# BeciuQwerty

Tastatură Android open source, cu aranjament QWERTY, făcută pentru cine scrie mult în română. Pornește de la [HeliBoard](https://github.com/Helium314/HeliBoard) și adaugă funcțiile din Gboard care îi lipseau. În aplicație, numele tastaturii este deocamdată **Tasta**.

[English summary below](#english)

## Ce face în plus față de HeliBoard

### Corectarea automată îți lasă cuvintele în pace

Dacă scrii un cuvânt care există în dicționar, tastatura nu îl înlocuiește cu alt cuvânt. Scrii „e”, apeși spațiu și rămâne „e”, nu devine „eu”. O literă singură nu se schimbă niciodată în alt cuvânt.

Tastatura adaugă în continuare diacriticele lipsă, de exemplu „sa” → „să” sau „si” → „și”. Face asta doar când propoziția arată clar că asta vrei.

Regula se numește *Păstrează cuvintele corecte* și este în Setări → Corectarea textului.

### Dicționar român nou

Dicționarul are aceleași cuvinte ca cel din HeliBoard, dar frecvențele vin din subtitrări în română (OpenSubtitles). Așa, cuvintele din vorbirea de zi cu zi urcă în sugestii. Dicționarul are și perechi de cuvinte, ca tastatura să ghicească mai bine cuvântul următor. Formele cu cratimă („într-o”, „s-a”, „n-am”) sunt incluse, iar ş și ţ cu sedilă au devenit ș și ț cu virgulă.

### Cuvintele pe care le tot anulezi dispar din sugestii

Dacă tastatura îți corectează un cuvânt și tu apeși ștergere imediat după, corectarea se anulează. Tastatura numără aceste anulări. După 3 anulări, cuvântul ajunge în lista *Cuvinte excluse*. De atunci nu mai apare în sugestii și nu mai este folosit la corectare. Îl poți scrie în continuare singur, iar ce ai scris tu rămâne neschimbat.

Lista este în Setări → Corectarea textului → Cuvinte excluse. Acolo poți:

- vedea de ce a fost exclus fiecare cuvânt;
- permite din nou un cuvânt;
- exclude un cuvânt de mână;
- alege după câte anulări se exclude un cuvânt.

### GIF-uri și stickere trimise direct în aplicație

Butonul GIF din bara de instrumente deschide un panou cu căutare, GIF-uri recente, populare, stickere și preferate. Cuvintele pentru căutare le scrii cu tastele tastaturii, ca în Gboard.

Când atingi un GIF, tastatura îl trimite ca imagine în aplicația deschisă, dacă aplicația acceptă imagini de la tastatură. Dacă nu acceptă, tastatura trimite linkul GIF-ului sau îl copiază, ca să-l poți lipi. Alegi varianta în Setări → GIF-uri și stickere. Discord, Element și TeamSpeak primesc mereu linkul, pentru că îl afișează ca GIF.

Tenor și-a închis API-ul public pe 30 iunie 2026, așa că GIF-urile vin de la [KLIPY](https://klipy.com), care a preluat locul lui Tenor. Opțional, poți folosi GIPHY. Ai nevoie de o cheie API gratuită:

1. Fă-ți cont pe [partner.klipy.com](https://partner.klipy.com).
2. Adaugă o platformă și copiază cheia API.
3. Deschide Setări → GIF-uri și stickere → Cheie API KLIPY și lipește cheia.

Tastatura folosește internetul doar pentru panoul de GIF-uri. Fără o cheie API, panoul arată doar GIF-urile recente și preferate.

### Tastare gestuală open source

Poți scrie trăgând degetul peste litere, fără biblioteca închisă de la Google pe care o cere HeliBoard. Decodorul este scris de la zero și folosește cuvintele din dicționarul principal. Pornește tastarea gestuală din Setări → Tastare gestuală.

## Instalare

1. Descarcă fișierul APK din [Releases](../../releases/latest).
2. Deschide-l pe telefon și permite instalarea din această sursă, dacă telefonul îți cere.
3. Deschide aplicația Tasta și urmează pașii: activează tastatura, apoi alege-o ca tastatură implicită.

Restul funcțiilor sunt cele din HeliBoard: istoric clipboard, emoji cu căutare, mod pentru o mână, tastatură plutitoare, rând de cifre, teme și altele.

## Ce a fost testat

Toate testele au rulat pe un emulator Android 16. Nu am testat încă pe un telefon real.

- Corectarea: „e” rămâne „e”; după 3 anulări, „mâine” intră în lista de cuvinte excluse, iar „maine” rămâne cum l-ai scris.
- GIF-uri în Element: GIF-ul a ajuns în conversație ca imagine animată (`image/gif`), pe un server Matrix local.
- GIF-uri în alte câmpuri: link trimis într-un câmp care primește doar text, căutare, stickere.
- Tastare gestuală: 38 de cuvinte românești recunoscute corect din 40.

Testele cu GIF-uri au folosit un server de test, nu KLIPY. WhatsApp, Instagram, Discord și TeamSpeak nu au fost testate, pentru că cer cont. Pentru ele, rezultatul depinde de ce acceptă fiecare aplicație.

## Compilare

Ai nevoie de Android SDK și NDK. Proiectul se compilează ca orice proiect Gradle:

```sh
./gradlew assembleRelease
```

Fișierul `tools/build-in-docker.sh` compilează proiectul într-un container Docker care are deja SDK-ul.

## Licență și mulțumiri

Codul este licențiat GPL-3.0, ca HeliBoard. Vezi [LICENSE](LICENSE).

Tastatura se bazează pe [HeliBoard](https://github.com/Helium314/HeliBoard), care se bazează pe [OpenBoard](https://github.com/openboard-team/openboard) și pe tastatura AOSP. Codul AOSP este licențiat Apache 2.0 ([LICENSE-Apache-2.0](LICENSE-Apache-2.0)). Iconița este licențiată CC BY-SA 4.0 ([LICENSE-CC-BY-SA-4.0](LICENSE-CC-BY-SA-4.0)). Frecvențele cuvintelor românești vin din corpusul OpenSubtitles.

## English

BeciuQwerty (called Tasta inside the app) is an open source QWERTY keyboard for Android, built on HeliBoard and tuned for Romanian. It adds:

- autocorrect that keeps any word that is in the dictionary, so "e" stays "e" instead of turning into "eu";
- a Romanian dictionary re-weighted with OpenSubtitles frequencies, with word pairs for next-word prediction;
- automatic exclusion of a word after you undo its correction 3 times, with a list in settings where you can allow it again;
- a GIF and sticker panel (KLIPY or GIPHY, free API key needed) that sends GIFs as images where the app accepts them, and falls back to the link or the clipboard;
- open source glide typing that does not need Google's closed library.

Tested on an Android 16 emulator only. A GIF sent from the keyboard arrived in Element as an animated image; WhatsApp, Instagram, Discord and TeamSpeak are untested. GPL-3.0, like HeliBoard.
