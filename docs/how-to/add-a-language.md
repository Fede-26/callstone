# Add a language

1. Copy `src/locales/en.json` to a file named after the two-letter language code, for example `src/locales/fr.json`.
2. Translate the values. Keep the keys and the placeholders, such as `{n}`, as they are.
3. Import the file in `src/lib/i18n.ts` and add it to `locales`. Add its code to the options of `language` in `src/lib/settings.ts`, and its
   name to every file of `src/locales` as `settings.language.<code>`.
4. Run `pnpm test`. The test fails if a text is missing or a placeholder differs.

The notification has its own texts, in `android/app/src/main/res/values-<code>/strings.xml`.

Unless the user chooses a language, the app uses the first one in the phone's settings that it has, or English.
