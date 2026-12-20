# Tablet-Dashboard
i wanted a simple dashboard with no ads and with my customizations so im making my own

An always-on dashboard for Android tablets (Android 8 or newer). It shows the time, date, battery, weather, the current and next calendar events, and controls for whatever is playing in Spotify or another music app.

## Running it

Open the folder in Android Studio, connect a tablet and press Run.

## Privacy

The weather tile asks for approximate location only. The app rounds it to about 1 km and sends it to Open-Meteo to get the forecast. It isn't sent anywhere else.

The calendar tile reads the calendars synced to the tablet. Your events never leave it.

The music tile needs notification access, because that is the only way Android lets an app control the music in another one. The app never reads your notifications, and asks Android not to send it any.

There are no ads, accounts or tracking.

## Credits

[Weather data by Open-Meteo.com](https://open-meteo.com/), under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Temperatures are rounded. Their free service is for non-commercial use only.
