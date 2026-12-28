import { describe, expect, it } from 'vitest';
import en from '../locales/en.json' with { type: 'json' };
import { catalogue, complete, names, valid, type Setting } from './settings.ts';

describe('settings', () => {
	it.each(names)('%s has a valid default and its texts', (name) => {
		const setting: Setting = catalogue[name];
		expect(valid(name, setting.default)).toBe(true);
		expect(en).toHaveProperty([`settings.${name}`]);
		expect(en).toHaveProperty([`settings.${name}.hint`]);
		// Distances have a unit instead of a text.
		if (setting.type === 'choice' && name !== 'radius') {
			for (const option of setting.options) {
				expect(en).toHaveProperty([`settings.${name}.${option}`]);
			}
		}
	});

	it('keeps the position off until every choice is there', () => {
		const mode = (beacon: Record<string, unknown>) => complete({ beacon }).beacon.mode;
		expect(complete({}).beacon).toEqual({ mode: 'off', hidden: {} });
		expect(mode({ mode: 'walk' })).toBe('off');
		expect(mode({ mode: 'walk', hidden: { car: 0 } })).toBe('off');
		expect(mode({ mode: 'walk', hidden: { walk: 4 } })).toBe('off');
		expect(mode({ mode: 'walk', hidden: { walk: 0 } })).toBe('walk');
		expect(mode({ mode: 'fixed', hidden: { fixed: 2 } })).toBe('off');
		expect(mode({ mode: 'fixed', hidden: { fixed: 2 }, latitude: 48, longitude: 2 })).toBe('fixed');
	});

	it('remembers the mode while the automatic sending is off', () => {
		const last = (value: unknown) => complete({ beacon: { mode: 'off', last: value } }).beacon;
		expect(last('fixed')).toEqual({ mode: 'off', last: 'fixed', hidden: {} });
		expect(last('boat')).toEqual({ mode: 'off', hidden: {} });
	});

	it('keeps the TNC on Bluetooth only if it is complete', () => {
		const tncDevice = { address: '00:00:5E:00:53:01', name: 'TNC' };
		expect(complete({ tncDevice }).tncDevice).toEqual(tncDevice);
		expect(complete({ tncDevice: { name: 'TNC' } })).not.toHaveProperty('tncDevice');
		expect(complete({})).not.toHaveProperty('tncDevice');
	});

	it('replaces what is missing, unknown or no longer valid', () => {
		const settings = complete({ theme: 'pink', radius: 50, port: 0, old: 1, latitude: 48 });
		expect(settings.theme).toBe('system');
		expect(settings.radius).toBe(50);
		expect(settings.port).toBe(14580);
		expect(settings).not.toHaveProperty('old');
		expect(settings.latitude).toBeUndefined();
	});

	it('refuses callsigns that would break the login', () => {
		for (const good of ['', 'N0CALL', 'N0CALL-7', 'N0CALL-15']) {
			expect(valid('callsign', good), good).toBe(true);
		}
		for (const bad of ['n0call', 'N0', 'N0CALL-', 'N0CALL-123', 'N0CALL pass 1']) {
			expect(valid('callsign', bad), bad).toBe(false);
		}
		for (const good of ['auto', '/>', '\\n', 'D&', '7#'])
			expect(valid('beaconSymbol', good), good).toBe(true);
		for (const bad of ['', '/', 'a>', '/|', '/~', '/ ', '/>>'])
			expect(valid('beaconSymbol', bad), bad).toBe(false);
		expect(valid('filter', 'r/1/2/3\r\nx')).toBe(false);
	});
});
