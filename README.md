# PrismTube

A clean, modern YouTube & YouTube Music client for Android with a frosted-glass UI, ad-free playback, Google account sign-in, Picture-in-Picture, and background playback.

## Features
- **BitChord Frosted-Glass UI**: Material 3 + Haze translucent bars, dynamic artwork palettes, and responsive portrait/landscape/fullscreen video player.
- **Ad-Free Playback**: Direct InnerTube + NewPipeExtractor stream resolution without YouTube ad pods.
- **Google Account & GMS Support**: In-app Google WebView sign-in with multi-account & Brand channel support, plus optional GMS/MicroG-compatible Cast and Google Drive backup (`AuthStore` / `YtMusicLoginScreen` / `DriveAuth`).
- **Picture-in-Picture (PiP)**: Auto-enter PiP on leave (Android 12+), manual PiP button on video controls, Play/Pause/Next/Background PiP actions, and seamless decoder handoff.
- **Background Playback**: Media3 `MediaLibraryService` foreground service keeps audio playing seamlessly when minimized or when the screen is off.

## Credits & License
Licensed under **GNU GPLv3** (see [LICENSE](LICENSE)).

- Built on [BitChord](https://github.com/kushagrasinghx/BitChord) by Kushagra Singh and contributors (UI, InnerTube/NewPipe stream resolver, WebView Google auth, Media3 background playback).
- Picture-in-Picture (`PictureInPictureHelper`, `PipActions`, `PipBounds`, `VideoAspectRatio`) ported from [Flow](https://github.com/Flow-Tube/Flow) by AE with preserved commit authorship.
