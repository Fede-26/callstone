import { expect, it } from 'vitest';
import { age, between, coordinates, day, distance, locator, plusCode } from './format.ts';
import en from '../locales/en.json' with { type: 'json' };
import { describe as symbol } from './symbols.ts';
import data from './symbols.json' with { type: 'json' };

it('tells ages in one unit', () => {
	const minute = 60_000;
	const texts = [0, 5, 59, 60, 47 * 60, 48 * 60].map((n) => age(0, n * minute));
	expect(texts).toEqual(['now', '5 min ago', '59 min ago', '1 h ago', '47 h ago', '2 days ago']);
});

it('tells the day of a message', () => {
	const now = new Date(2026, 2, 30, 0, 5).getTime();
	expect(day(new Date(2026, 2, 30, 0, 1).getTime(), now)).toBe('today');
	// The day before has 23 hours in much of Europe.
	expect(day(new Date(2026, 2, 29, 0, 1).getTime(), now)).toBe('yesterday');
	expect(day(new Date(2026, 2, 28, 23, 59).getTime(), now)).toBe('Saturday, March 28');
});

it('measures distance and direction', () => {
	const paris = { latitude: 48.8566, longitude: 2.3522 };
	const london = { latitude: 51.5074, longitude: -0.1278 };
	const { km, bearing } = between(paris, london);
	expect(km).toBeCloseTo(343.6, 0);
	expect(bearing).toBeCloseTo(330, 0);
	expect(between(paris, paris).km).toBe(0);
	expect(distance(100, 'imperial')).toBe('62 mi');
	expect(distance(3.21, 'metric')).toBe('3.2 km');
});

it('writes coordinates', () => {
	expect(coordinates(48.8566, -2.3522, 'minutes')).toBe("48°51.40'N 002°21.13'W");
	expect(coordinates(48.99999, 2, 'minutes')).toBe("49°00.00'N 002°00.00'E");
	expect(locator(48.8566, 2.3522)).toBe('JN18eu');
	expect(locator(90, 180)).toBe('RR99xx');
});

it('knows every symbol', () => {
	for (const icon of Object.keys(data.icons)) expect(en).toHaveProperty([`symbol.${icon}`]);
	for (let code = 33; code < 127; code++) {
		for (const table of ['/', '\\', 'L', '3']) {
			const { paths, color } = symbol(table + String.fromCharCode(code));
			expect(paths.length).toBeGreaterThan(0);
			expect(color).toMatch(/^#/);
		}
	}
	expect(symbol('L&')).toMatchObject({ overlay: 'L', name: 'Gateway' });
	expect(symbol('/M').original).toBeUndefined();
});

it('writes Plus Codes', () => {
	// From the test data of github.com/google/open-location-code.
	expect(plusCode(20.3700625, 2.7821875)).toBe('7FG49QCJ+2V');
	expect(plusCode(47.0000625, 8.0000625)).toBe('8FVC2222+22');
	expect(plusCode(-41.2730625, 174.7859375)).toBe('4VCPPQGP+Q9');
	expect(plusCode(90, 1)).toBe('CFX3X2X2+X2');
});
