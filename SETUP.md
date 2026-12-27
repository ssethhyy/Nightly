# Setting up Nightly

Nightly runs straight away with sample people, so you can look around before setting anything up.
To use it for real you need to do four things, in this order:

1. [Run the app](#1-run-the-app)
2. [Create the backend in Supabase](#2-create-the-backend-in-supabase)
3. [Turn on Google sign-in](#3-turn-on-google-sign-in)
4. [Add your keys](#4-add-your-keys)

After that, each person [connects their watch](#5-connect-a-watch) on their own phone.

## 1. Run the app

1. Open the project folder in Android Studio and wait for the sync to finish.
2. Connect a phone with USB debugging on, or start an emulator (Android 11 or newer).
3. Press Run.

The app says that you are looking at sample data. That goes away after step 4.

## 2. Create the backend in Supabase

Everything is in one file: `supabase/migrations/20261227000000_nightly_schema.sql`. It makes the tables, the
security rules, the leaderboard functions and the storage for profile pictures. Choose **one** way to run it.

### Option A: paste it in (quickest)

1. Open your project on [supabase.com/dashboard](https://supabase.com/dashboard).
2. Go to **SQL Editor** and start a new query.
3. Paste the whole file and press **Run**. It should say "Success. No rows returned".

Run it once only. Running it again gives errors because the tables already exist.

### Option B: let Claude do it

This links Claude Code to your Supabase project, so it can also make later changes for you.

1. Find your project ID in the dashboard under **Project Settings > General**.
2. In a terminal in the project folder, run this with your own ID in it:

   ```powershell
   claude mcp add --scope project --transport http supabase "https://mcp.supabase.com/mcp?project_ref=YOUR_PROJECT_ID"
   ```

3. Sign in. Choose supabase in the list, then **Authenticate**:

   ```powershell
   claude /mcp
   ```

4. Start a new Claude Code session in this folder and ask: "Apply the migration in supabase/migrations to my project,
   then run the security advisors."

Keep the project ID in the address. Without it, Claude can reach every project in your account.

### Option C: the Supabase command line

```powershell
npx supabase login
```

```powershell
npx supabase link --project-ref YOUR_PROJECT_ID
```

```powershell
npx supabase db push --remote
```

## 3. Turn on Google sign-in

### In Google Cloud

1. Open [console.cloud.google.com](https://console.cloud.google.com) and create a project called Nightly.
2. Go to **Google Auth Platform** and fill in the app name and your email. Choose **External**.
3. Under **Audience**, add your own account as a test user. To let everyone in, see
   [step 7](#7-open-sign-in-to-everyone).
4. Under **Clients**, create a client of type **Web application**. In **Authorized redirect URIs**, add
   `https://YOUR_PROJECT_ID.supabase.co/auth/v1/callback`. Keep the client ID and the secret.
5. Create a second client of type **Android**:
   - Package name: `com.nightly.app`
   - SHA-1: the fingerprint of the key that signs the app. This command shows it for builds made on this computer.
     Change the first path if Android Studio is installed somewhere else:

     ```powershell
     & "D:\androidStudio\jbr\bin\keytool.exe" -list -v -alias androiddebugkey -keystore "$env:USERPROFILE\.android\debug.keystore" -storepass android
     ```

You need both clients. The Android one is never typed in anywhere in the app, but sign-in fails without it.

### In Supabase

1. Go to **Authentication > Sign In / Providers > Google** and turn it on.
2. In **Client IDs**, enter the web client ID first, then a comma, then the Android client ID.
3. Enter the web client's secret and save. Leave **Skip nonce checks** off.

## 4. Add your keys

The keys go in a file called `.env` in the project folder. If it is not there yet, copy the template:

```powershell
Copy-Item .env.template .env
```

Then open `.env` and fill in the three lines. Git ignores it, so your keys stay on your computer.

| Name | Where to find it |
| --- | --- |
| `SUPABASE_URL` | Supabase, **Project Settings > Data API**. Looks like `https://abc.supabase.co`. A `/rest/v1/` on the end is fine, the app removes it |
| `SUPABASE_PUBLISHABLE_KEY` | Supabase, **Project Settings > API Keys**. Starts with `sb_publishable_` |
| `GOOGLE_WEB_CLIENT_ID` | The **web** client ID from step 3. Ends in `.apps.googleusercontent.com` |

Never put the secret key (`sb_secret_` or `service_role`) in the app. It bypasses every security rule.

Run the app again. It now opens with "Continue with Google".

## 5. Connect a watch

Each person does this on their own phone, in the app under **Profile > Sleep sources**.

### Garmin

Connect both of these. Garmin always comes first when both have data.

- **Garmin key**: gives the real Garmin sleep score, time asleep, time in each stage and vitals.
  Tap **Get a key**, create one on Garmin Connect, then paste it into Nightly.
- **Health Connect**: gives the stage timeline. Garmin's Personal API does not include it. In the Garmin Connect app,
  turn on sharing sleep with Health Connect, then connect Health Connect in Nightly.

Good to know:

- Keys expire after the time you choose, at most a year. Nightly tells you when Garmin stops accepting yours.
- The key is encrypted on the phone. It is never sent to Supabase or to friends.
- Garmin offers this API for personal, non-commercial use. Everyone should create their own key. For a public or
  paid app, you would have to apply for Garmin's Health API instead.

### Other watches

Turn on Health Connect sharing in the watch's own app, then connect Health Connect in Nightly. Health Connect has no
sleep score, so Nightly works one out from time asleep, stages and wake-ups. The app marks it as "Score estimated by
Nightly". It is not Garmin's formula, so a Garmin score and an estimated one are not measured in exactly the same way.

## 6. Share it with friends

Build an APK with **Build > Generate App Bundles or APKs > Generate APKs**, then send them the file from
`app/build/outputs/apk/debug`. Then add each other by code under **Profile > Friends**.

If you later sign the app with a different key, for example for Google Play, add another Android client in Google Cloud
with that key's SHA-1.

## 7. Open sign-in to everyone

Google only lets you press **Publish app** once the Branding page is complete. It asks for a home page and a privacy
policy on the web, which are ready in the `website` folder.

1. Read `website/privacy.html` and `website/terms.html`. They are published as yours, so change anything that is not
   right.
2. The pages are online at <https://ssethhyy.github.io/Nightly/>. Every change to the `website` folder that is pushed to
   `main` is published by itself after about a minute.
3. Prove that the site is yours: open [Google Search Console](https://search.google.com/search-console), add
   `https://ssethhyy.github.io/Nightly/` as a **URL prefix**, choose **HTML tag**, and paste the tag into
   `website/index.html` where the comment says so. Push it, wait a minute, then press **Verify**. Use the same Google
   account as in Google Cloud.
4. In **Google Auth Platform > Branding**, fill in and save:
   - App name and user support email
   - Home page: `https://ssethhyy.github.io/Nightly/`
   - Privacy policy: `https://ssethhyy.github.io/Nightly/privacy.html`
   - Terms of service: `https://ssethhyy.github.io/Nightly/terms.html`
   - Authorized domains: `ssethhyy.github.io` and `YOUR_PROJECT_ID.supabase.co`
   - Developer contact email
   - Leave the logo empty for now. In a published app, a logo has to be verified by Google.
5. Under **Data Access**, keep only `openid`, `userinfo.email` and `userinfo.profile`. Anything more can need a review.
6. Reload **Audience**, check that the user type is **External**, and press **Publish app**.

To show the app's name and logo on Google's screen, use **Verify Branding** on the Branding page afterwards. This is
optional for signing in.

Publishing here only opens sign-in. People still need the app itself, from the APK in step 6 or from Google Play.

## If something goes wrong

| What you see | What to check |
| --- | --- |
| Sample data after step 4 | Both Supabase lines are filled in, and the app was built again |
| "Google sign-in did not work" | The Android client has the right package name and SHA-1. Changes can take a few minutes |
| "Could not sign in to Nightly" | The web client ID comes first in Supabase, and Google is turned on there |
| "Could not load" right after signing in | The SQL from step 2 ran without errors |
| Garmin does not accept the key | It expired or was copied only partly. Create a new one |
| A score but no timeline | Health Connect is connected, and Garmin Connect shares sleep with it |

## For later changes

Run the app's tests. They also draw every screen into `app/build/screenshots`:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

With your keys filled in, the walkthrough of the sample version is skipped. This runs the tests without your keys:

```powershell
.\gradlew.bat :app:testDebugUnitTest "-PenvFile=.env.template"
```

Test the database rules on a throwaway local database:

```powershell
npm install --no-save @electric-sql/pglite; node supabase/tests/run.mjs
```
