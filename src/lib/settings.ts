import type icons from './icons.json';

/**
 * Every setting of the app. The settings page, its search and the checks on saved values come from this list.
 *
 * To add one: a line here, and its texts in src/locales, as settings.<name> and settings.<name>.hint, plus
 * settings.<name>.<option> for each option. The radio engine reads callsign, transmit, beacon,
 * beaconSymbol, beaconComment, beaconMicE, beaconStatus, server, port, filter, radius, keepDays and
 * those that start with tnc: see Radio.kt.
 */
type Page = 'beacon' | 'station' | 'connection' | 'tnc' | 'map' | 'appearance' | 'general' | 'data';
type TncLink = 'tcp' | 'usb' | 'ble' | 'audio' | 'mic';
/** Only the TNC connections in [links] use it, or all of them. With [sending] it matters only if the radio transmits. */
type Common = {
	icon: keyof typeof icons;
	page: Page;
	advanced?: true;
	links?: TncLink[];
	sending?: true;
};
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

/** Without 'beacon', which has a page of its own. */
export const pages: Exclude<Page, 'beacon'>[] = [
	'station',
	'connection',
	'tnc',
	'map',
	'appearance',
	'general',
	'data'
];

export const catalogue = {
	callsign: {
		icon: 'id',
		page: 'station',
		type: 'text',
		default: '',
		pattern: /^([A-Z0-9]{3,6}(-[A-Z0-9]{1,2})?)?$/,
		upper: true,
		required: true
	},
	transmit: { icon: 'send', page: 'station', type: 'toggle', default: true },
	/** A table, or a letter or digit over the alternate table, and a code. It has a page of its own. */
	beaconSymbol: {
		icon: 'mood-smile',
		page: 'beacon',
		type: 'text',
		default: 'auto',
		pattern: /^(auto|[/\\A-Z0-9][!-{}])$/
	},
	/** Other apps cut longer ones, and the two excluded characters have a meaning in APRS. */
	beaconComment: {
		icon: 'message',
		page: 'beacon',
		type: 'text',
		default: '',
		pattern: /^[^|~\p{Cc}]{0,43}$/u
	},
	/** The short format of many radios. It has no room for the name of the app. */
	beaconMicE: { icon: 'send', page: 'beacon', type: 'toggle', default: false },
	/** Only for Mic-E. Without the emergency: some radios sound an alarm, so nobody must send it by mistake. */
	beaconStatus: {
		icon: 'flag',
		page: 'beacon',
		type: 'choice',
		default: 'off_duty',
		options: ['off_duty', 'en_route', 'in_service', 'returning', 'committed', 'special', 'priority']
	},
	radius: {
		icon: 'radar',
		page: 'connection',
		type: 'choice',
		default: 100,
		options: [25, 50, 100, 200, 400]
	},
	server: {
		icon: 'server',
		page: 'connection',
		advanced: true,
		type: 'text',
		default: 'rotate.aprs2.net',
		pattern: /^[A-Za-z0-9.-]+$/
	},
	port: {
		icon: 'plug',
		page: 'connection',
		advanced: true,
		type: 'number',
		default: 14580,
		min: 1,
		max: 65535
	},
	filter: {
		icon: 'filter',
		page: 'connection',
		advanced: true,
		type: 'text',
		default: '',
		pattern: /^[\x20-\x7e]{0,200}$/
	},
	tncLink: {
		icon: 'antenna',
		page: 'tnc',
		type: 'choice',
		default: 'tcp',
		options: ['tcp', 'usb', 'ble', 'audio', 'mic']
	},
	tncHost: {
		icon: 'server',
		page: 'tnc',
		links: ['tcp'],
		type: 'text',
		default: '',
		pattern: /^[A-Za-z0-9.:-]*$/
	},
	tncPort: {
		icon: 'plug',
		page: 'tnc',
		links: ['tcp'],
		type: 'number',
		default: 8001,
		min: 1,
		max: 65535
	},
	tncPtt: {
		icon: 'plug',
		page: 'tnc',
		links: ['audio'],
		type: 'choice',
		default: 'vox',
		options: ['vox', 'rts', 'dtr']
	},
	/** In hertz. With 0 the engine takes the best one of the sound card. */
	tncRate: {
		icon: 'radar',
		page: 'tnc',
		links: ['audio', 'mic'],
		type: 'choice',
		default: 0,
		options: [0, 8000, 11025, 16000, 22050, 44100, 48000]
	},
	/** As a percentage. */
	tncLevel: {
		icon: 'radar',
		page: 'tnc',
		links: ['audio'],
		sending: true,
		type: 'number',
		default: 50,
		min: 1,
		max: 100
	},
	/** In milliseconds. */
	tncDelay: {
		icon: 'clock',
		page: 'tnc',
		links: ['audio'],
		sending: true,
		type: 'number',
		default: 300,
		min: 100,
		max: 2000
	},
	/** How many check bytes to send. The modem of the phone receives them in any case. */
	tncFx25: {
		icon: 'checks',
		page: 'tnc',
		links: ['audio'],
		sending: true,
		type: 'choice',
		default: 0,
		options: [0, 16, 32, 64]
	},
	/** Only a TNC with a real serial port behind its USB chip needs it. */
	tncBaud: {
		icon: 'plug',
		page: 'tnc',
		links: ['usb'],
		advanced: true,
		type: 'number',
		default: 115200,
		min: 1200,
		max: 921600
	},
	/** Off: a radio needs a licence, and its channel is shared. */
	tncTransmit: {
		icon: 'send',
		page: 'tnc',
		links: ['tcp', 'usb', 'ble', 'audio'],
		type: 'toggle',
		default: false
	},
	/** It works only together with tncTransmit. */
	tncDigipeat: {
		icon: 'refresh',
		page: 'tnc',
		links: ['tcp', 'usb', 'ble', 'audio'],
		sending: true,
		type: 'toggle',
		default: false
	},
	/** Off: the test can connect to APRS-IS, and some users never want that. */
	tncTest: {
		icon: 'radar',
		page: 'tnc',
		links: ['tcp', 'usb', 'ble', 'audio'],
		sending: true,
		type: 'toggle',
		default: false
	},
	tncGateway: { icon: 'world', page: 'tnc', type: 'toggle', default: false },
	/** Up to 8 digipeaters, as many as a frame can hold. */
	tncPath: {
		icon: 'antenna',
		page: 'tnc',
		links: ['tcp', 'usb', 'ble', 'audio'],
		sending: true,
		advanced: true,
		type: 'text',
		default: 'WIDE1-1,WIDE2-1',
		upper: true,
		pattern: /^([A-Z0-9]{1,6}(-(\d|1[0-5]))?(,(?=.)|$)){0,8}$/
	},
	mapStyle: {
		icon: 'map',
		page: 'map',
		type: 'choice',
		default: 'auto',
		options: ['auto', 'light', 'dark', 'color']
	},
	mapAge: { icon: 'clock', page: 'map', type: 'choice', default: 6, options: [1, 6, 24, 0] },
	mapLabels: { icon: 'tag', page: 'map', type: 'toggle', default: true },
	objects: { icon: 'flag', page: 'map', type: 'toggle', default: true },
	theme: {
		icon: 'sun',
		page: 'appearance',
		type: 'choice',
		default: 'system',
		options: ['system', 'light', 'dark']
	},
	/** The colours are in app.css. */
	accent: {
		icon: 'palette',
		page: 'appearance',
		type: 'choice',
		default: 'teal',
		options: ['teal', 'green', 'purple', 'rust', 'blue', 'grey']
	},
	symbols: {
		icon: 'icons',
		page: 'appearance',
		type: 'choice',
		default: 'callstone',
		options: ['callstone', 'original']
	},
	start: {
		icon: 'home',
		page: 'appearance',
		type: 'choice',
		default: 'map',
		options: ['map', 'stations']
	},
	language: {
		icon: 'language',
		page: 'general',
		type: 'choice',
		default: 'system',
		options: ['system', 'en', 'it']
	},
	units: {
		icon: 'ruler-2',
		page: 'general',
		type: 'choice',
		default: 'metric',
		options: ['metric', 'imperial']
	},
	coordinates: {
		icon: 'map-pin',
		page: 'general',
		type: 'choice',
		default: 'decimal',
		options: ['decimal', 'minutes', 'locator', 'plus']
	},
	keepDays: { icon: 'calendar', page: 'data', type: 'choice', default: 7, options: [1, 7, 30] }
} as const satisfies Record<string, Setting>;

export type Name = keyof typeof catalogue;
type Value<S extends Setting> = S extends Choice
	? S['options'][number]
	: S extends Toggle
		? boolean
		: S extends Text
			? string
			: number;
/** Where the position comes from, and how often it leaves if it is automatic. */
export const modes = ['fixed', 'walk', 'car'] as const;
export type Mode = (typeof modes)[number];
export type Beacon = {
	mode: Mode | 'off';
	/** The mode on the page of the position, also while the automatic sending is off. */
	last?: Mode;
	/** Digits of the position to hide, from 0 to 3. Missing until the user chooses. */
	hidden: Partial<Record<Mode, number>>;
	/** The place of a fixed station. */
	latitude?: number;
	longitude?: number;
};

/** [latitude] and [longitude] are the centre of the area to listen to: missing until the user chooses it. */
export type Settings = { -readonly [N in Name]: Value<(typeof catalogue)[N]> } & {
	latitude?: number;
	longitude?: number;
	/** The TNC on Bluetooth that the user chose. */
	tncDevice?: { address: string; name: string };
	beacon: Beacon;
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

function completeBeacon(saved: Record<string, unknown>): Beacon {
	const hidden: Beacon['hidden'] = {};
	const chosen = (saved.hidden ?? {}) as Record<string, unknown>;
	for (const mode of modes) {
		if ([0, 1, 2, 3].includes(chosen[mode] as number)) hidden[mode] = chosen[mode] as number;
	}
	const beacon: Beacon = { mode: 'off', hidden };
	if (within(saved.latitude, 90) && within(saved.longitude, 180)) {
		beacon.latitude = saved.latitude as number;
		beacon.longitude = saved.longitude as number;
	}
	const last = modes.find((m) => m === saved.last);
	if (last) beacon.last = last;
	const mode = modes.find((m) => m === saved.mode);
	// Without the choice of the precision, or without a place, nothing may leave.
	if (mode && hidden[mode] !== undefined && (mode !== 'fixed' || beacon.latitude !== undefined)) {
		beacon.mode = mode;
	}
	return beacon;
}

/** Saved settings, with the default in place of what is missing or no longer valid. */
export function complete(
	saved: Record<string, unknown> & { beacon?: Record<string, unknown> }
): Settings {
	const settings: Record<string, unknown> = {};
	for (const name of names) {
		settings[name] = valid(name, saved[name]) ? saved[name] : catalogue[name].default;
	}
	if (within(saved.latitude, 90) && within(saved.longitude, 180)) {
		settings.latitude = saved.latitude;
		settings.longitude = saved.longitude;
	}
	const { address, name } = (saved.tncDevice ?? {}) as Record<string, unknown>;
	if (typeof address === 'string' && typeof name === 'string' && address) {
		settings.tncDevice = { address, name };
	}
	settings.beacon = completeBeacon(saved.beacon ?? {});
	return settings as Settings;
}
