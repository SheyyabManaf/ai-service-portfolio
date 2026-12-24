# أذان البيت — Home Adhan tablet app

An Android app that turns a tablet that is always plugged in into a home prayer display:

- **Adhan at every prayer**, played through the tablet speaker at a volume set per prayer
  (Fajr quieter by default), with an optional separate Fajr adhan.
- **أذكار الصباح والمساء** on a schedule that follows sunrise and sunset each day
  (for example 30 minutes before sunrise, 45 minutes before sunset), played from a YouTube link.
- **Hijri calendar** (Umm al-Qura) with Ramadan, the two Eids, Arafah, Ashura, the white days and a
  countdown to the next occasion.
- **Islamic geometric wallpapers** that change colour with the time of day.
- **Phone remote**: a small page on the home Wi-Fi with buttons for morning azkar, evening azkar,
  stop and test.
- Night dimming, a burn-in guard, Arabic and English, 12- or 24-hour clock.

Prayer times are calculated on the tablet (no internet needed), with 11 methods including Umm al-Qura,
Muslim World League, ISNA, Egypt, Karachi, Dubai, Kuwait, Qatar, Singapore, Turkey and UOIF. The
calculation matches the reference Adhan library to within one minute (see `tools/test`). In Ramadan,
Umm al-Qura Isha is 120 minutes after Maghrib, following the official calendar.

## Install on the tablet

1. Copy `bayt-adhan.apk` to the tablet and open it. Allow "install unknown apps" when Android asks.
2. Open **أذان البيت** and allow notifications.
3. Go to **الإعدادات** (Settings):
   - **تجهيز الجهاز** (Tablet setup): tap **تفعيل** on every row until each shows ✓.
     *Display over other apps* lets the azkar open by themselves; *battery* keeps Android from
     stopping the app; *home screen* makes the app reopen after a power cut.
   - **الموقع** (Location): choose your city, or tap *Use tablet location*. Check that the tablet's
     time zone shown there is right.
   - **الأذان** (Adhan): choose an adhan audio file (MP3) and, if you like, a separate Fajr adhan.
     Until a file is chosen the tablet's alarm sound plays. Use ▶ to test each prayer's volume.
   - **الأذكار** (Azkar): choose the morning and evening azkar audio files and set the minutes from
     sunrise and sunset. A saved file plays offline, even with the screen off; the YouTube link is
     only used when no file is chosen.
4. Leave the app open. It keeps the screen on and dims it at night.

### Phone remote

Settings → **التحكم من الجوال** shows an address like `http://192.168.1.42:8765/abc123/`.
Open it in the phone's browser on the same Wi-Fi and add it to the home screen. Giving the tablet a
fixed address in the router keeps the link working.

## Notes

- Audio files can be MP3, M4A or MP4 (the sound track of a video file plays too).
- Without a file, the azkar play from YouTube and need internet. If a video does not allow playback
  inside other apps, the tablet opens it in the YouTube app instead.
- No adhan recording is bundled with the app; choose one you like from the tablet's files.

## Build

The app has no Gradle or library dependencies. It is plain Java plus an HTML/CSS/JS interface in
`app/src/main/assets/www`.

```bash
ANDROID_SDK=/path/to/sdk ./build.sh     # needs platforms/android-34 and build-tools
# If the SDK's d8 rejects your JDK's class files, point D8_JAR at a newer r8.jar from Google's Maven.
```

The first build creates a signing key in `keystore/` (not committed). Keep it: an update must be
signed with the same key, or the old app has to be uninstalled first (which clears its settings).

`tools/test` compares the prayer times with the Adhan JavaScript library; `tools/preview` renders
the interface in a browser with sample data.
