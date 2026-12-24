import { expect, test } from 'vitest';
import en from '../locales/en.json' with { type: 'json' };
import { valid } from './settings.ts';
import { categories, legend } from './symbols.ts';

test('every symbol of the legend has a name, and every category a title', () => {
	const entries = legend(true);
	expect(entries.length).toBeGreaterThan(150);
	for (const { key } of entries) expect(en).toHaveProperty([key]);
	for (const category of categories) expect(en).toHaveProperty([`legend.${category}`]);
});

test('every symbol of the legend can be chosen', () => {
	for (const [symbol] of legend(true).map((e) => e.symbols)) {
		expect(valid('beaconSymbol', symbol), symbol).toBe(true);
	}
});

test('symbols with the same icon share an entry', () => {
	const count = (apart: boolean) => legend(apart).flatMap((e) => e.symbols).length;
	expect(count(false)).toBe(count(true));
	expect(legend(false).length).toBeLessThan(legend(true).length);
});
