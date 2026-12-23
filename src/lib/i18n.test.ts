import { readdirSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { locales, pick, t } from './i18n.ts';

const placeholders = (text: string) => (text.match(/\{\w+\}/g) ?? []).sort();

describe('translations', () => {
	it('lists every file of src/locales', () => {
		const files = readdirSync('src/locales').map((f) => f.replace('.json', ''));
		expect(Object.keys(locales).sort()).toEqual(files.sort());
	});

	it.each(Object.keys(locales))('%s has every text, with the same placeholders', (language) => {
		const texts: Record<string, string> = locales[language];
		expect(Object.keys(texts).sort()).toEqual(Object.keys(locales.en).sort());
		for (const [key, english] of Object.entries(locales.en)) {
			expect(texts[key].trim(), key).not.toBe('');
			expect(placeholders(texts[key]), key).toEqual(placeholders(english));
		}
	});
});

describe('pick', () => {
	it('takes the first language it speaks', () => {
		expect(pick(['de-DE', 'it-IT', 'en-US'])).toBe('it');
	});
	it('falls back to English', () => {
		expect(pick(['de-DE'])).toBe('en');
		expect(pick([])).toBe('en');
	});
});

it('fills placeholders', () => {
	expect(t('engine.idle', { version: '1.2.3' }, 'en')).toBe('Ready, version 1.2.3');
});
