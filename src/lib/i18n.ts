import en from '../locales/en.json' with { type: 'json' };
import it from '../locales/it.json' with { type: 'json' };

export type Key = keyof typeof en;

/** To add a language: add its file to src/locales, then list it here and among the options in settings.ts. */
export const locales: Record<string, Record<Key, string>> = { en, it };

/** The first language the user prefers that Callstone speaks, or English. */
export function pick(preferred: readonly string[]): string {
	return preferred.map((tag) => tag.split('-')[0].toLowerCase()).find((l) => l in locales) ?? 'en';
}

export let locale = pick(globalThis.navigator?.languages ?? []);

/** To call before the first screen: texts already on the screen do not change. */
export function speak(language: string) {
	if (language in locales) locale = language;
}

/** The text of a key, with each {name} replaced by its value. */
export function t(
	key: Key,
	values: Record<string, string | number> = {},
	language = locale
): string {
	return locales[language][key].replace(/\{(\w+)\}/g, (whole, name) =>
		String(values[name] ?? whole)
	);
}

/** For a key built from data, such as the name of a symbol. */
export const has = (key: string): key is Key => key in en;
