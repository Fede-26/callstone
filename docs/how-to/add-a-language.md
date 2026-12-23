# Add a language

1. Copy `src/locales/en.json` to a file named after the two-letter language code, for example `src/locales/fr.json`.
2. Translate the values. Keep the keys and the placeholders, such as `{version}`, as they are.
3. Import the file in `src/lib/i18n.ts` and add it to `locales`.
4. Run `pnpm test`. The test fails if a text is missing or a placeholder differs.

The app uses the first language in the phone's settings that it has, or English.
