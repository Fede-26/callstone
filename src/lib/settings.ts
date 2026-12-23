/**
 * Every setting of the app. The settings page, its search and the checks on saved values come from this list.
 *
 * To add one: a line here, and its texts in src/locales, as settings.<name> and settings.<name>.hint, plus
 * settings.<name>.<option> for each option. The radio engine reads callsign, server, port, filter, radius and keepDays:
 * see Radio.kt.
 */
type Page = 'station' | 'connection' | 'map' | 'appearance' | 'general' | 'data';
type Common = { page: Page; advanced?: true };
export type Choice = Common & {
	type: 'choice';
	default: string | number;
	options: readonly (string | number)[];
};
export type Toggle = Common & { type: 'toggle'; default: boolean };
export type Text = Common & {
	type: 'text';
	default: string;
	pattern: RegExp;
	upper?: true;
	required?: true;
};
export type Num = Common & { type: 'number'; default: number; min: number; max: number };
export type Setting = Choice | Toggle | Text | Num;

export const pages: Page[] = ['station', 'connection', 'map', 'appearance', 'general', 'data'];

export const catalogue = {
	callsign: {
		page: 'station',
		type: 'text',
		default: '',
		pattern: /^([A-Z0-9]{3,6}(-[A-Z0-9]{1,2})?)?$/,
		upper: true,
		required: true
	},
	radius: { page: 'connection', type: 'choice', default: 100, options: [25, 50, 100, 200, 400] },
	server: {
		page: 'connection',
		advanced: true,
		type: 'text',
		default: 'rotate.aprs2.net',
		pattern: /^[A-Za-z0-9.-]+$/
	},
	port: {
		page: 'connection',
		advanced: true,
		type: 'number',
		default: 14580,
		min: 1,
		max: 65535
	},
	filter: {
		page: 'connection',
		advanced: true,
		type: 'text',
		default: '',
		pattern: /^[\x20-\x7e]{0,200}$/
	},
	mapStyle: {
		page: 'map',
		type: 'choice',
		default: 'auto',
		options: ['auto', 'light', 'dark', 'color']
	},
	mapAge: { page: 'map', type: 'choice', default: 6, options: [1, 6, 24, 0] },
	mapLabels: { page: 'map', type: 'toggle', default: true },
	objects: { page: 'map', type: 'toggle', default: true },
	theme: {
		page: 'appearance',
		type: 'choice',
		default: 'system',
		options: ['system', 'light', 'dark']
	},
	symbols: {
		page: 'appearance',
		type: 'choice',
		default: 'callstone',
		options: ['callstone', 'original']
	},
	start: { page: 'appearance', type: 'choice', default: 'map', options: ['map', 'stations'] },
	language: { page: 'general', type: 'choice', default: 'system', options: ['system', 'en', 'it'] },
	units: { page: 'general', type: 'choice', default: 'metric', options: ['metric', 'imperial'] },
	coordinates: {
		page: 'general',
		type: 'choice',
		default: 'decimal',
		options: ['decimal', 'minutes', 'locator', 'plus']
	},
	keepDays: { page: 'data', type: 'choice', default: 7, options: [1, 7, 30] }
} as const satisfies Record<string, Setting>;

export type Name = keyof typeof catalogue;
type Value<S extends Setting> = S extends Choice
	? S['options'][number]
	: S extends Toggle
		? boolean
		: S extends Text
			? string
			: number;
/** [latitude] and [longitude] are the centre of the area to listen to: missing until the user chooses it. */
export type Settings = { -readonly [N in Name]: Value<(typeof catalogue)[N]> } & {
	latitude?: number;
	longitude?: number;
};

export const names = Object.keys(catalogue) as Name[];

export function valid(name: Name, value: unknown): boolean {
	const s: Setting = catalogue[name];
	switch (s.type) {
		case 'choice':
			return s.options.includes(value as string | number);
		case 'toggle':
			return typeof value === 'boolean';
		case 'text':
			return typeof value === 'string' && s.pattern.test(value);
		case 'number':
			return Number.isInteger(value) && Number(value) >= s.min && Number(value) <= s.max;
	}
}

const within = (value: unknown, limit: number) =>
	typeof value === 'number' && Math.abs(value) <= limit;

/** Saved settings, with the default in place of what is missing or no longer valid. */
export function complete(saved: Record<string, unknown>): Settings {
	const settings: Record<string, unknown> = {};
	for (const name of names) {
		settings[name] = valid(name, saved[name]) ? saved[name] : catalogue[name].default;
	}
	if (within(saved.latitude, 90) && within(saved.longitude, 180)) {
		settings.latitude = saved.latitude;
		settings.longitude = saved.longitude;
	}
	return settings as Settings;
}
