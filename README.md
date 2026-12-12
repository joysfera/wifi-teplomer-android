# WiFi Teploměr for Android

Android app and home screen widget for my [WiFi thermometer project](https://teploty.info/ "Teploty.info"). It shows the current values of your sensors stored at Teploty.info: temperatures, humidity, pressure, CO₂, switches, relays and so on.

The user interface is in English and Czech.

## Features

### App
- List of all your sensors, grouped by device, refreshed automatically every minute while the app is open. A countdown bar shows the time to the next refresh; tap it to refresh now.
- Values outside their configured range are shown in bold, red when too high and blue when too low.
- Switches and relays are shown as on/off icons.
- Trend arrows (↗ → ↘) show whether a value has been rising, steady or falling recently. You can turn them off in settings.
- Tap a value to open its graph at Teploty.info, or a sensor name to open your Teploty.info profile. This works in the widget too.

### Widget
- Shows the same sensor values, trend arrows and icons as the app, and it can be resized.
- You can place several widgets. Each one has its own login, its own sensor selection and its own font size, so for example one widget can show only the outdoor sensors.
- The header shows the time of the last successful download, so you can always see how fresh the values are.
- The header buttons refresh the widget and open its settings.
- It follows the system light/dark theme.

### Settings
- Teploty.info login and password
- Font size
- Trend arrows on/off
- Choice of the sensors to show. "All sensors" resets the choice.

## Try it out
To try it, tap "Try the demo" on the first screen, or sign in with login `demo` and an empty password.

## How the widget refreshes
The widget refreshes itself:
- about every 3 minutes while the screen is on,
- right after the screen is turned on or the phone is unlocked.

While the screen is off it downloads nothing, and it never wakes the phone up just to refresh. If a download fails, the widget shows "Error" and the header keeps the time of the last good download.

Keeping a widget up to date reliably is harder than it sounds. Android, and even more the various OEM versions of it, kill background apps aggressively, and a widget counts as one. See [Don't kill my app!](https://dontkillmyapp.com/) for how bad it is on some phones. The current approach uses a non-waking alarm and listens for screen events. The git log records what was tried over the years and what helped. If the widget still stops refreshing on your phone, try turning off battery optimization for the app.

## Requirements
- Android 6.0 (API 23) or newer; the app targets Android 16 (API 36)
- An account at [Teploty.info](https://teploty.info/), or the demo login above

## Building
Open the project in Android Studio and run it. It's a single module (`app`) written in Java, built with Gradle and the Android Gradle Plugin 8.x. The source code is in `app/src/main/java/cz/pstehlik/wifiteplomer/`:

| File | Purpose |
|------|---------|
| `MainActivity` | the app's main screen |
| `LoginActivity` | settings: login, font size, trend arrows |
| `HelpActivity` | help page: what the app is for, how to add the widget |
| `SelectSensorActivity`, `TreeAdapter`, `TreeItem` | sensor selection |
| `WidgetProvider` | widget lifecycle, refresh alarm, click handling |
| `WidgetService`, `AppWidgetViewsFactory` | downloading the data and building the widget's rows |
| `MyBroadcastReceiver` | screen on/off and unlock events |
| `MyApplication` | re-registers the screen receiver when the app process starts |

## Contributing
Pull requests with improvements are welcome.

## License
GNU GPL v3, see [LICENSE](LICENSE).

Enjoy

petr@pstehlik.cz
