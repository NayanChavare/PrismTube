# PrismTube

A clean, modern YouTube & YouTube Music client for Android with a frosted-glass UI, ad-free playback powered by Morphe patches, multi-account Google sign-in, Shorts & Live HLS support, Picture-in-Picture, and background playback.

## Features
- **BitChord Frosted-Glass UI**: Material 3 + Haze translucent bars, dynamic artwork palettes, Home/Subscriptions/Shorts/Library tabs, and responsive Watch & Fullscreen video players.
- **Morphe Spoofing & Ad-Free Playback**: Uses [Morphe](https://github.com/MorpheApp/morphe-patches) video stream spoofing (`TV_SABR` default, configurable in Settings → Miscellaneous), SABR/UMP incremental streaming, live HLS playback, JavaScript `n`/`sig` solving, BotGuard PoToken minting, and ad hiding without NewPipeExtractor/InnerTubeX dependencies.
- **Interactive Video & Shorts Player**: Double-tap left/right to seek ±10s, press-and-hold for 2x playback speed, selectable playback speed (`0.5x`–`3x`), multi-language audio tracks, captions, Shorts likes & comments, and Watch history/watchtime tracking.
- **Google Account & GMS Support**: In-app Google WebView sign-in, dedicated Account screen with multi-account & Brand channel switching, confirmation-protected account removal, plus optional GMS/MicroG-compatible Cast and Google Drive backup (`AuthStore` / `YtMusicLoginScreen` / `DriveAuth`).
- **Picture-in-Picture & Background Playback**: Auto-enter PiP on leave (Android 12+), manual PiP controls, and Media3 `MediaLibraryService` foreground background playback with lock-screen controls.

## Credits & License
Licensed under **GNU GPLv3** (see [LICENSE](LICENSE)).

- Stream spoofing, SABR/UMP & PoToken concepts, JavaScript signature/challenge handling, ad hiding, and background playback restrictions removal credited to **[Morphe (`morphe-patches`)](https://github.com/MorpheApp/morphe-patches)** and contributors (`MorpheStreamResolver`, `MorpheClientType`, `MorpheJavaScript`, `MorpheJsEngineSolver`, `SabrProtocol`).
- Built on **[BitChord](https://github.com/kushagrasinghx/BitChord)** by Kushagra Singh and contributors (UI, InnerTube client/parsers, WebView Google auth, Media3 background playback).
- Picture-in-Picture (`PictureInPictureHelper`, `PipActions`, `PipBounds`, `VideoAspectRatio`) ported from **[Flow](https://github.com/Flow-Tube/Flow)** by AE with preserved commit authorship.
