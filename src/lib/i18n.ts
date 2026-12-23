import en from '../locales/en.json' with { type: 'json' };
import it from '../locales/it.json' with { type: 'json' };

export type Key = keyof typeof en;

/** To add a language: add its file to src/locales, then list it here. */
export const locales: Record<string, Record<Key, string>> = { en, it };

/** The first language the user prefers that Callstone speaks, or English. */
export function pick(preferred: readonly string[]): string {
	return preferred.map((tag) => tag.split('-')[0].toLowerCase()).find((l) => l in locales) ?? 'en';
}

export const locale = pick(globalThis.navigator?.languages ?? []);

/** The text of a key, with each {name} replaced by its value. */
export function t(key: Key, values: Record<string, string> = {}, language = locale): string {
	return locales[language][key].replace(/\{(\w+)\}/g, (whole, name) => values[name] ?? whole);
}
