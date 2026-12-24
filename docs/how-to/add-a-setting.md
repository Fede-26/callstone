# Add a setting

1. Add a line to `catalogue` in `src/lib/settings.ts`, with page, type, default and limits.
   If it matters only with some radio connections, or only while the radio transmits, add `links` or `sending`: the page then hides it when it has no effect.
2. Add its texts to every file of `src/locales`: `settings.<name>`, `settings.<name>.hint`, and `settings.<name>.<option>` for each option.
3. Read it in the interface with `app.settings.<name>`. If the radio engine needs it, read it in `Radio.kt`.
4. Run `pnpm test`: it checks the default and the texts.
