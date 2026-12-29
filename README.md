# Dot Widgets

31 dot-matrix home screen widgets for Android 12 and later, designed for the Nothing Phone (4a) Pro.
Design: https://claude.ai/artifact/1GRMidTjzEjo2bmtT6SaRc

## Build

Needs JDK 17+ and the Android SDK (platform 36).

    ./gradlew test             # draws every widget into build/shots and checks taps, sizes and data
    LIVE=1 ./gradlew test      # also calls the real services that need no key
    ./gradlew assembleRelease  # signed only if keystore.properties exists

`keystore.properties` (never commit it) holds `storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
Updates install over the old version only when signed with the same key.

## Where things are

| File | What it does |
|---|---|
| `Widgets.kt` | The list of widgets and how each one is drawn |
| `Face.kt` | Colours, dot sizes, text sizes, buttons |
| `Render.kt` | Turns a drawing into a real home screen widget |
| `Net.kt`, `Parse.kt` | Downloads, and turning answers into readings |
| `Services.kt` | Timers, taps, torch, music |
| `MainActivity.kt` | The setup screen |
| `wordpress/dot-widgets` | Plugin for the updates, server load and leads widgets |

To add a widget: write its drawing, add a line to the `W` list, run `python3 tools/gen.py`, add `preview_<name>.png`.

## What each widget needs

- **Nothing:** Clock, Tall clock, Analog clock, Battery disc, Torch, Volume, Ringer, Year, Month, Tasks, Water, Habit, Claude widgets
- **Permission:** Next event (calendar), Music (notification access), silent mode on Ringer
- **City name:** Weather (Open-Meteo, free for non-commercial use)
- **Site address:** Uptime (checked from the phone), Domain expiry
- **PageSpeed Insights API key:** Page speed, Web vitals
- **Google service account:** Search clicks, Keyword rank (Search Console), Visitors (Analytics)
- **WordPress plugin and application password:** Site updates, Server load, New leads
- **GitHub token:** Commits, Deploy status

Keys are encrypted on the phone and are sent only to the service they belong to.

The text font is Host Grotesk (SIL Open Font License, see `licenses`). This project is not made by or connected with Nothing or Anthropic.
