<p align="center">
  <img src="docs/banner.png" alt="GBHome" width="100%">
</p>

<p align="center">
  <b>Your games, the way a console should show them.</b><br>
  A fast, controller-first home screen for the Anbernic RG Rotate.
</p>

<p align="center">
  <a href="https://github.com/mindspotgb/GBDroid"><b>Get it with GBDroid</b></a> ·
  <a href="../../releases/latest">Download APK</a> ·
  <a href="#features">Features</a> ·
  <a href="#building">Building</a>
</p>

## Features

- **27 systems**, read straight from your ROM folders
- **Several looks**: cartridges and discs, carousel, list and more
- **Automatic artwork**: covers, logos and labels, or your own images
- **One press to play**, in RetroArch or in standalone emulators
- **Favorites and recents**, with your Android games and apps too
- **Send games over Wi-Fi** from a browser on your PC or phone
- **Six languages**: English, Portuguese, Spanish, French, German and Italian

GBHome comes with [GBDroid](https://github.com/mindspotgb/GBDroid) and uses its
system service to open and close games.

## Building

You need Python 3.10+, JDK 17 and the Android SDK (platform `android-34` and
build-tools).

```
python build.py
```

The APK goes to `out/`. Without `local/signing.properties` it is signed with a
debug key, which cannot update an official build.

To search ScreenScraper, put your own developer credential in
`local/screenscraper.txt` (`devid`, `devpassword` and `softname`, one
`key=value` per line). Without it, GBHome uses the libretro artwork.

## License and credits

[GPL-3.0](LICENSE). Artwork and data sources are in [CREDITS.md](CREDITS.md).
Games, BIOS files and emulators are not included.
