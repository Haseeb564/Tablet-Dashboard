# Tablet-Dashboard
i wanted a simple dashboard with no ads and with my customizations so im making my own

An always-on dashboard for Android tablets (Android 8 or newer). It shows the time, date, battery, weather, the current and next calendar events, and controls for whatever is playing in Spotify or another music app.

## Installing it

1. On the tablet, download the APK from the [latest release](https://github.com/Haseeb564/Tablet-Dashboard/releases/latest) and open it. Android first asks you to allow installing apps from your browser. Samsung tablets may block it while Auto Blocker is on, under Settings > Security and privacy.
2. Open Dashboard and tap each tile that asks for a permission.
3. If Android says the music tile's setting is restricted, open Settings > Apps > Dashboard, tap the three dots in the corner, choose **Allow restricted settings**, and try again. Android does this for apps from outside the Play Store.

To update, install the newer APK over the old one. Your settings stay.

To build it yourself instead, open the folder in Android Studio, connect a tablet and press Run. That installs a separate app called Dashboard test.

## Using it

Tapping the calendar tile opens your calendar. Tapping the music tile shows the song full screen, with its cover, a bar to move through it and any extra buttons your music app offers, such as shuffle.

The settings button in the top corner lets you pick a digital or analogue clock, 24-hour or AM/PM time, turn tiles off, drag them into a different order, put them on the left or right, and change night mode.

To have it start by itself while charging, pick **Dashboard** in the tablet's settings under Display > Screen saver. Tap the clock to close it. Some brands leave that setting out, but the app works full screen on any tablet.

In a dark room, the dashboard turns dim red. Tablets without a light sensor do this from 10 pm to 7 am instead. You can turn this off or change how dim it gets in the settings.

## Privacy

A tile that's turned off doesn't look anything up. Without the weather tile, the app sends nothing at all.

The weather tile asks for approximate location only. The app rounds it to about 1 km and sends it to Open-Meteo to get the forecast. It isn't sent anywhere else. The app also remembers the last rounded location on the tablet, so the weather works as a screen saver.

The calendar tile reads the calendars synced to the tablet. Your events never leave it. As a screen saver, the dashboard can be seen without unlocking the tablet, including your events.

The music tile needs notification access, because that is the only way Android lets an app control the music in another one. The app never reads your notifications, and asks Android not to send it any. It reads the song, its cover and the music app's queue, so it can show the next song as soon as you skip. None of that leaves the tablet. It can also see which music apps are installed, and remembers the last one you used, so it can open it when nothing is playing.

There are no ads, accounts or tracking.

## Credits

[Weather data by Open-Meteo.com](https://open-meteo.com/), under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Temperatures are rounded. Their free service is for non-commercial use only.
