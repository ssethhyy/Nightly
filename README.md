<img src="docs/icon.png" width="96" alt="">

# Nightly

An Android app for comparing sleep scores with your friends.

<p>
  <img src="docs/screenshots/home-dark.png" width="24%" alt="Home, with last night's top five">
  <img src="docs/screenshots/leaderboard.png" width="24%" alt="Leaderboard with everyone">
  <img src="docs/screenshots/sleep-dark.png" width="24%" alt="Your own sleep score and stages">
  <img src="docs/screenshots/person.png" width="24%" alt="A friend's sleep">
</p>

The people in these pictures are made up.

## What it does

- **Leaderboard** for last night and for the past week. The best score gets a crown.
- **Sleep stages** as a timeline of the night or as a ring, and a bar graph of your past week.
- **Your sleep** with score, time asleep, stages, restlessness, a short summary and tips for tonight.
- **Privacy** choices for each person. Friends always see your score, and you decide on the rest.
- **Garmin first.** Garmin scores are used when there are any. Health Connect covers other watches and adds the timeline.
- **Friends** are added with a code and have to accept.

## Try it

You need [Android Studio](https://developer.android.com/studio) and a phone or emulator with Android 11 or newer.

```shell
git clone https://github.com/ssethhyy/Nightly.git
```

Open the folder in Android Studio and press **Run**. Without any keys, the app opens with sample people.

## Use it for real

Nightly needs your own Supabase project and Google sign-in. Copy the template, then fill in your keys:

```shell
cp .env.template .env
```

| Key | What it is |
| --- | --- |
| `SUPABASE_URL` | The address of your Supabase project |
| `SUPABASE_PUBLISHABLE_KEY` | The publishable key, never the secret one |
| `GOOGLE_WEB_CLIENT_ID` | The client ID of your Google **web** client |

[SETUP.md](SETUP.md) goes through every step: the database, Google sign-in, Garmin and Health Connect.
Git ignores `.env`, so your keys stay on your computer.

## How it is built

Kotlin, Jetpack Compose and Material 3 Expressive, with Supabase for accounts and data.

| Folder | What is in it |
| --- | --- |
| `app/src/main/java/com/nightly/app/ui` | Screens, components and theme |
| `app/src/main/java/com/nightly/app/data` | Supabase, Garmin, Health Connect and syncing |
| `app/src/main/java/com/nightly/app/domain` | Scores, summaries and tips |
| `supabase` | The database, its security rules and their tests |
| `website` | Home page, privacy policy and terms, published with GitHub Pages |

## Tests

On Windows, use `.\gradlew.bat` in place of `./gradlew`.

```shell
./gradlew :app:testDebugUnitTest
```

The database rules have their own tests, which run on a temporary database on your computer:

```shell
npm install --no-save @electric-sql/pglite
node supabase/tests/run.mjs
```

## Good to know

- Garmin's Personal API is for personal, non-commercial use. Everyone creates their own key.
- Health Connect has no sleep score, so Nightly estimates one and says so.
- Nightly is not medical advice.

## Links

- [Website](https://ssethhyy.github.io/Nightly/), [privacy policy](https://ssethhyy.github.io/Nightly/privacy.html) and
  [terms](https://ssethhyy.github.io/Nightly/terms.html)
- [How to contribute](CONTRIBUTING.md)

## Credits

- [Google Sans Flex](licenses/GoogleSansFlex-OFL.txt), under the SIL Open Font License
- Some interface patterns come from [android-common](.ai/android-common-main) by sameerasw.com, under the MIT License

## Licence

Nightly is under the [MIT License](LICENSE). The font and the code named under Credits keep their own licences.
