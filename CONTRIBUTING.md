# Contributing

1. For anything bigger than a small fix, open an issue first.
2. Create a branch from `main`.
3. Follow [SETUP.md](SETUP.md) if your change needs a real account. The sample version is enough for most of the interface.
4. Run the tests. They also draw every screen into `app/build/screenshots`.

   ```shell
   ./gradlew :app:testDebugUnitTest
   ```

5. Open a pull request and fill in the template.

## Keep private things private

- Never commit `.env`, keys or tokens. New settings go into `.env.template` with an empty value.
- Do not post real sleep data, email addresses or friend codes in issues and pull requests.
- If you find a security problem, do not open an issue. Use the contact address in the
  [privacy policy](https://ssethhyy.github.io/Nightly/privacy.html).

## Database changes

Add a new file to `supabase/migrations`. Do not change one that people have already run. Then run the tests in
`supabase/tests`.
