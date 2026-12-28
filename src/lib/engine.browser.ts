import type { Connection, Coverage, Engine, Line, Message, Point, Station } from './engine.ts';

/** Invented stations around Paris, to work on the interface in a desktop browser. */
const minute = 60_000;
const start = Date.now();
const seeds: [string, string, number, number, number, string, Partial<Station>?][] = [
	['N0CALL-9', '/>', 48.87, 2.33, 0, 'On the road', { onAir: start }],
	['N0CALL', '/-', 48.8, 2.42, 12, 'QTH'],
	['N1CALL-7', '/[', 48.83, 2.24, 3, 'Walking'],
	['N1CALL-10', 'L&', 48.91, 2.36, 25, 'LoRa iGate'],
	['N2CALL-1', '\\#', 48.95, 2.12, 41, 'Fill-in digipeater'],
	['N2CALL-11', '/O', 48.7, 2.55, 1, 'Balloon'],
	['N3CALL', '/_', 48.76, 2.16, 95, '220/004g005t077'],
	['N4CALL-2', '/r', 48.85, 2.52, 200, '145.600MHz T088 -060 City repeater'],
	['N5CALL-5', '/M', 48.89, 2.47, 8, ''],
	['N6CALL', '/m', 48.82, 2.36, 18, ''],
	['438.925-R', '/r', 48.9, 2.2, 9, 'T123 -760', { sender: 'N0CALL' }],
	// In the same place, or nearly.
	['N6CALL-1', '/_', 48.82, 2.36, 22, 'Weather'],
	['N6CALL-10', 'L&', 48.82, 2.36, 4, 'LoRa iGate'],
	['N5CALL', '/-', 48.8902, 2.4702, 15, 'QTH'],
	['RALLY 1', '\\c', 48.86, 2.4, 6, 'Meeting point', { sender: 'N0CALL' }]
];
const stations = new Map<string, Station>(
	seeds.map(([name, symbol, latitude, longitude, age, comment, more]) => [
		name,
		{
			name,
			heard: start - age * minute,
			located: start - age * minute,
			packets: 3,
			live: true,
			raw: `${name}>APRS,TCPIP*,qAC,T2TEST:=4850.00N/00220.00E${symbol[1]}${comment}`,
			position: { latitude, longitude, symbol, comment, ambiguity: 0 },
			...more
		}
	])
);
const points: [number, number, number][] = [];
const lines: Record<Line, Connection> = {
	internet: { state: 'off', since: start },
	tnc: { state: 'off', since: start }
};
const saved = () => JSON.parse(localStorage.getItem('settings') ?? '{}');
let revision = 1;
let passcode = false;
let beaconSent: number | undefined;
let unrestricted = false;
let coverage: Coverage = { testing: false };
const marks = new Map<string, Point>();
let messages: Message[] = [
	{
		id: 1,
		peer: 'N0CALL-9',
		text: 'Are you on 145.500?',
		time: start - 40 * minute,
		attempts: 0,
		state: 'read'
	},
	{
		id: 2,
		peer: 'N0CALL-9',
		text: 'Yes, listening',
		time: start - 38 * minute,
		attempts: 1,
		state: 'delivered'
	},
	{
		id: 3,
		peer: 'N1CALL-7',
		text: 'At the summit',
		time: start - 9 * minute,
		attempts: 0,
		state: 'unread'
	},
	{
		id: 4,
		peer: 'N3CALL',
		text: 'How is the weather?',
		time: start - 90 * minute,
		attempts: 6,
		state: 'unanswered'
	}
];
const change = (id: number, state: Message['state']) =>
	(messages = messages.map((m) => (m.id === id ? { ...m, state } : m)));

/** Each message is sent and acknowledged after a few seconds, and N0CALL-9 answers. */
function deliver(id: number, peer: string) {
	setTimeout(() => change(id, 'sent'), 1000);
	setTimeout(() => {
		change(id, 'delivered');
		if (peer !== 'N0CALL-9') return;
		const answer = { id: messages.length + 1, peer, text: 'Roger', time: Date.now(), attempts: 0 };
		messages = [...messages, { ...answer, state: 'unread' }];
	}, 4000);
}

function drive() {
	const car = stations.get('N0CALL-9')!;
	const angle = (Date.now() - start) / 60_000;
	const latitude = 48.86 + 0.05 * Math.sin(angle);
	const longitude = 2.34 + 0.08 * Math.cos(angle);
	const now = Date.now();
	points.push([now, latitude, longitude]);
	stations.set(car.name, {
		...car,
		heard: now,
		located: now,
		packets: car.packets + 1,
		position: { ...car.position!, latitude, longitude, course: 88, speedKmh: 54, altitudeM: 35 }
	});
	revision++;
}

export const simulated: Engine = {
	load: async () => ({
		version: 'dev',
		settings: saved(),
		passcode
	}),
	save: async ({ settings }) => localStorage.setItem('settings', JSON.stringify(settings)),
	listen: async ({ line, on }) => {
		const other =
			line === 'tnc'
				? {
						server:
							{ usb: 'Pico', ble: saved().tncDevice?.name, audio: 'USB Audio', mic: 'Phone' }[
								saved().tncLink as string
							] ?? `${saved().tncHost}:${saved().tncPort ?? 8001}`,
						verified: saved().tncTransmit && saved().tncLink !== 'mic'
					}
				: { server: 'T2TEST', verified: passcode };
		lines[line] = on
			? { state: 'connected', since: Date.now(), ...other }
			: { state: 'off', since: Date.now() };
	},
	reconnect: async () => {},
	search: async () => {
		await new Promise((done) => setTimeout(done, 1500));
		return {
			tncs: [
				{ address: '00:00:5E:00:53:01', name: 'TNC-1A2B', signal: -52, paired: true },
				{ address: '00:00:5E:00:53:02', name: 'TNC-3C4D', signal: -74, paired: false },
				{ address: '00:00:5E:00:53:03', name: 'TNC-5E6F', signal: -91, paired: false }
			].filter((t) => lines.tnc.state === 'off' || t.address !== saved().tncDevice?.address)
		};
	},
	changes: async ({ after }) => {
		if (lines.internet.state === 'connected' && revision % 3 === 0) drive();
		else revision++;
		return {
			revision,
			...lines,
			stations: after < revision ? [...stations.values()] : [],
			messageRevision: revision,
			messages,
			points: [...marks.values()],
			coverage,
			beaconSent
		};
	},
	track: async ({ name }) => ({ points: name === 'N0CALL-9' ? points : [] }),
	clear: async () => stations.clear(),
	log: async () => ({
		lines: [
			{ time: start, text: 'Connecting to 192.0.2.1:14580, one of 2 for example.org' },
			{ time: start + 80, text: '# Login by user not allowed' },
			{ time: start + 2100, text: 'Connected to T2TEST' }
		]
	}),
	packets: async ({ after }) => ({
		packets: [...stations.values()]
			.map((s, i) => ({
				id: i + 1,
				time: s.heard,
				onAir: !!s.onAir,
				sent: i % 3 === 2,
				text: s.raw
			}))
			.filter((p) => p.id > after)
	}),
	level: async () => ({ level: Math.round(50 + 50 * Math.sin(Date.now() / 2000)) }),
	passcode: async ({ value }) => {
		passcode = value !== undefined;
		const { internet } = lines;
		if (internet.state === 'connected') lines.internet = { ...internet, verified: passcode };
	},
	write: async ({ to, text }) => {
		const id = messages.length + 1;
		messages = [
			...messages,
			{ id, peer: to, text, time: Date.now(), attempts: 0, state: 'queued' }
		];
		deliver(id, to);
	},
	retry: async ({ id }) => {
		change(id, 'queued');
		deliver(id, messages.find((m) => m.id === id)!.peer);
	},
	read: async ({ peer }) => {
		messages = messages.map((m) =>
			m.peer === peer && m.state === 'unread' ? { ...m, state: 'read' } : m
		);
	},
	deleteConversation: async ({ peer }) => {
		messages = messages.filter((m) => m.peer !== peer);
	},
	allowLocation: async () => ({ allowed: true }),
	battery: async ({ ask }) => ({ unrestricted: (unrestricted ||= ask) }),
	locate: async () => {
		const sent = Object.values(lines).some((c) => c.state === 'connected' && c.verified);
		if (sent) beaconSent = Date.now();
		return { sent };
	},
	mark: async ({ time, ...point }) => {
		const now = Date.now();
		const sends = Object.values(lines).some((c) => c.state === 'connected' && c.verified);
		marks.set(point.name, {
			...point,
			until: now + time,
			removed: false,
			sent: sends ? now : undefined
		});
		if (!sends) return;
		const { name, latitude, longitude, symbol, comment } = point;
		stations.set(name, {
			name,
			sender: saved().callsign,
			heard: now,
			located: now,
			packets: 1,
			live: true,
			raw: `;${name}*`,
			position: { latitude, longitude, symbol, comment, ambiguity: 0 }
		});
	},
	test: async () => {
		coverage = { ...coverage, testing: true };
		setTimeout(
			() => (coverage = { testing: false, gateway: 'N1CALL-10', heard: Date.now() }),
			4000
		);
		return { started: true };
	},
	unmark: async ({ name }) => {
		marks.delete(name);
		const station = stations.get(name);
		if (station) stations.set(name, { ...station, live: false });
	},
	addListener: async () => ({ remove: async () => {} })
};
