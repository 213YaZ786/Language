# Language

Speech recognition and translation for Android, on the phone. No account, no tracking, no ads.

- Writes what you say with the phone's own recognizer when it has your
  language, else with Whisper (Base or Small), fetched once when you ask.
- Translates text between 58 languages, on the phone, each language fetched
  when you ask.
- Writes out a sound shared to it, and saves its words as subtitles (SRT or
  WebVTT).
- Spoken punctuation, off until you turn it on: "comma", "new line" and
  "scratch that" do what they say, in English, French, Spanish, German, Italian
  and Portuguese.
- Try it in the app: words appear as you speak; Copy, Share, Clear.
- Set it as the phone's voice input in Android's settings.
- Nothing runs in the background. The microphone is open only while you
  listen.

The connections: the speech model (voiceinput.futo.org), once, only when you ask;
the translation languages (firefox-settings-attachments.cdn.mozilla.net), only when
you ask; and a check for a new version on GitHub. Each can be turned off in Settings.

Permissions: the microphone, while you dictate; the network and its state, to say
when a download goes over mobile data; installing its own updates, and a notification
for them, only if you turn that on; hiding other apps' floating windows over the
dictation panel; reading whether Android's Advanced Protection is on, to block
screenshots then.

## Credits

- [Transcribro](https://github.com/soupslurpr/Transcribro) by soupslurpr
  (ISC), the model for this app.
- [whisper.cpp](https://github.com/ggml-org/whisper.cpp) (MIT) and OpenAI's
  [Whisper](https://github.com/openai/whisper) models (MIT).
- [whisper-acft](https://github.com/futo-org/whisper-acft) by FUTO (MIT), the
  Base and Small models tuned for a short audio context.
- [Joplin](https://github.com/laurent22/joplin) (AGPL-3.0-or-later), the short
  audio context given to whisper (WhisperSession.cpp).
- [Anti-Vocale](https://github.com/RisorseArtificiali/anti-vocale) (Apache
  License 2.0), the subtitle files; whisper.cpp, their long phrases cut.
- [Hex](https://github.com/anomalyco/hex) by Christopher Langton (MIT), the
  punctuation said by name (SpokenPunctuation.kt).
- [Screenwide](https://github.com/overpolish/screenwide) by overpolish
  (GPL-3.0-or-later), the spoken commands (SpokenCommands.kt,
  SpokenTranscript.kt).
- [Marmalade STT](https://github.com/maxwhipw/marmalade-stt-android) (Apache
  License 2.0), the voice keyboard's grouped edits.
- [NotallyX](https://github.com/PhilKes/NotallyX) (GPL-3.0), the name of a
  shared file.
- [Silero VAD](https://github.com/snakers4/silero-vad) (MIT), the voice
  detector.
- Android Open Source Project (Apache License 2.0).
- [Kõnele speechutils](https://github.com/Kaljurand/speechutils) (Apache
  License 2.0).
- Icons: Material Icons by Google, Apache License 2.0.
- [offline-translator](https://github.com/DavidVentura/offline-translator)
  by DavidVentura (GPL-3.0): the engine bindings in `engine/`.
  [translator-rs](https://github.com/DavidVentura/translator-rs) (MIT) and
  [slimt](https://github.com/jerinphilip/slimt) (Bergamot, GPL-2.0 with no
  version named, so any version) are its engine.
- [Firefox Translations models](https://github.com/mozilla/firefox-translations-models)
  by Mozilla (MPL-2.0), fetched from Firefox's Remote Settings.

## Licence

GPL-3.0, see [LICENSE](LICENSE) (offline-translator's code is GPL-3.0).

Transcribro's notice:

    ISC License

    Copyright (c) 2024-2025 soupslurpr

    Permission to use, copy, modify, and/or distribute this software for any
    purpose with or without fee is hereby granted, provided that the above
    copyright notice and this permission notice appear in all copies.

    THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
    WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
    MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
    ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
    WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
    ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
    OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

Hex's notice:

    MIT License

    Copyright (c) 2026 Christopher Langton

    Permission is hereby granted, free of charge, to any person obtaining a copy
    of this software and associated documentation files (the "Software"), to deal
    in the Software without restriction, including without limitation the rights
    to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
    copies of the Software, and to permit persons to whom the Software is
    furnished to do so, subject to the following conditions:

    The above copyright notice and this permission notice shall be included in all
    copies or substantial portions of the Software.

    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
    FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
    AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
    LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
    OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
    SOFTWARE.
