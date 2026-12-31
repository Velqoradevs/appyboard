<p align="center"><img src="docs/icon.png" width="128" alt="AppyBoard logo: a small keyboard under a drop of oil"></p>
<h1 align="center">AppyBoard</h1>
<p align="center">A free glass keyboard for Android. It has no internet permission.</p>
<p align="center">
<a href="https://github.com/Velqoradevs/appyboard/releases/latest"><b>Download for Android</b></a> &nbsp;·&nbsp;
<a href="https://velqoradevs.github.io/appyboard/"><b>Try it in your browser</b></a>
</p>

<p align="center"><img src="docs/media/swipe.gif" width="360" alt="Words being drawn across the keys"> <img src="docs/media/looks.gif" width="360" alt="The keyboard changing backdrops and glass"></p>

<p align="center"><img src="docs/media/new.gif" width="560" alt="Oil running over the keys, then bubbles, sparkles, spirals and confetti"></p>

<p align="center"><img src="docs/media/landscape.webp" width="720" alt="Landscape mode: letters at both edges and a number pad in the middle"></p>

## What it does

- **Draw words or tap them.** Swipe writing, corrections you can undo with one press of delete, next words, and words it learns from you.
  Roman Hindi and Urdu words are left alone.
- **32 languages.** Hindi, Urdu, Arabic, Persian, Bengali, Tamil, Spanish, French, German, Russian, Turkish and more. Slide along the space
  key to change. All but Marathi and Gujarati have suggestions, corrections and swipe writing.
- **Fancy letters in any app.** Pick 𝓢𝓬𝓻𝓲𝓹𝓽, 𝗕𝗼𝗹𝗱, 𝕲𝖔𝖙𝖍𝖎𝖈, Ⓑⓤⓑⓑⓛⓔⓢ or twelve others and the message goes out in it; friends need no app to see it.
  They exist for English letters and digits. A font of your own goes out as a picture, in apps that take pictures from a keyboard.
- **Keys that move.** They squish, bounce, wobble like jelly or send a wave through their neighbours. A drop of oil runs out over the glass,
  or bubbles, sparkles, spirals, confetti or your own pictures fly off.
- **Landscape mode.** On its side the keyboard splits for two thumbs, with a number pad in the middle, or without, or in one wide block.
- **Two arrangements.** AppyBoard's own, and Galaxy Style with round tool buttons, a row of numbers, and comma and full stop beside space.
- **Real glass.** Two kinds: Dewdrop, and iOS 26, where every key bends and splits the light behind it. 12 backdrops, including your own photo
  or two colours of your choice.
- **Emoji** with skin tones, and fitting ones offered after a word.
- **Voice typing** through the speech service already on your phone.
- **Your own fonts and key sounds.** Load a TTF or OTF, or your own sound files. Six sound sets come with it.
- **Tools above the keys:** clipboard, text editing, one-handed mode, number row, light and dark. Drag them into the order you like.
- **TalkBack** reads every key.

<p align="center"><img src="docs/media/opening.gif" width="250" alt="The app opening through a lens of oil"> <img src="docs/media/app.gif" width="250" alt="Moving through the app with its glass bar"> <img src="docs/media/typing.gif" width="250" alt="Typing with corrections"></p>

<p align="center"><img src="docs/media/fonts.webp" width="190" alt="Letter styles for messages"> <img src="docs/media/galaxy.webp" width="190" alt="Galaxy Style"> <img src="docs/media/hindi.webp" width="190" alt="Hindi keyboard"> <img src="docs/media/effects-page.webp" width="190" alt="Press effects in the settings"></p>

<p align="center"><img src="docs/media/home.webp" width="190" alt="Home screen"> <img src="docs/media/look.webp" width="190" alt="Look screen"> <img src="docs/media/keys-dark.webp" width="190" alt="Dark iOS 26 glass keys"> <img src="docs/media/emoji.webp" width="190" alt="Emoji page"></p>

## Privacy

AppyBoard does not ask for the internet permission, so Android does not let it go online. No account, no adverts, no tracking.

| Where | What happens |
|---|---|
| Password fields | No suggestions, no corrections, nothing remembered |
| Private browsing | Corrections work, nothing is learned |
| Clipboard | Last six copied texts, in memory only |
| A message sent as a picture | Made on the phone. The last one is kept until the next, and only the app you sent it to can open it |
| Microphone | Asked for only when you use voice typing. Your phone's speech service does the listening, under its own privacy rules |

## Install

1. Download `AppyBoard-1.1.0-Android.apk` from [the latest release](https://github.com/Velqoradevs/appyboard/releases/latest) and open it.
   Android asks once whether your browser may install apps.
2. Open AppyBoard. The Home tab takes you to the two switches Android needs: turn the keyboard on, then choose it.
   Android shows the same warning for every keyboard you add.

Android 6.0 or newer. The bending glass needs Android 13; older phones get a simpler version.

**Tested so far:** 1.1.0 on an Android 16 emulator, and a build before 1.0.0 on a Samsung Galaxy A13 with Android 14. Other versions should
work but have not been tried. The language layouts were checked by program against each language's most common words, not yet by people who
write them every day. If something is off on your phone, please [open an issue](https://github.com/Velqoradevs/appyboard/issues).

## Build it

Needs JDK 17, Android SDK 36 and Gradle 9.5. Put `sdk.dir=...` in `local.properties`.

    gradle testDebugUnitTest lintDebug
    gradle assembleRelease

Written in Kotlin with Android's own APIs, no libraries. The release build is unsigned; sign it with your own key.

| File | Job |
|---|---|
| `BoardService` | The keyboard service that joins the parts |
| `TextEditor`, `WordEngine`, `Swipe`, `NextWords` | Text, suggestions, corrections, swiped words |
| `FieldPolicy` | The one place that decides what a field allows: suggest, learn, remember |
| `Language`, `LetterStyle`, `Picture` | The 32 layouts, the letter styles, and messages sent as pictures |
| `Effects`, `Oil` | What keys do when pressed, what flies off them, and the oil film |
| `KeyboardLayout`, `KeyboardView`, `KeyNodes` | Where keys are, how they are drawn and touched, what TalkBack hears |
| `Glass`, `Optics`, `Painter`, `PressLens` | The glass, made away from the typing thread |
| `Liquid`, `Dock`, `MeasuredGlass`, `Motion`, `Opening` | The app's own screens |
| `tools/make_words.py`, `tools/make_site_languages.py` | Make the word lists, and the layouts for the website |
| `tools/make_logo.sh`, `tools/pack_film.py`, `tools/make_sounds.py` | Render the logo and the opening's film, prepare the sounds |

## Credits

wordfreq (CC BY-SA 4.0), Emojibase (MIT), liquid_glass_widgets (MIT), liquid-glass (MIT), AndroidLiquidGlass (Apache 2.0),
Android Open Source Project sounds (Apache 2.0), kbsim (MIT), apple-music-effect (MIT), which renders the logo and the opening. Full texts:
[NOTICES.txt](app/src/main/assets/NOTICES.txt).

Website photos are CC0, from Unsplash through Wikimedia Commons; its font is Onest (SIL Open Font License).

"iPhone Style" is a tuned recording of a mechanical switch, not Apple's sound. AppyBoard is not connected with Apple, Google or Samsung.

© 2026 Velqora Technologies. The code is here to read; no licence to reuse it has been chosen yet. Third-party parts keep their own licences.
