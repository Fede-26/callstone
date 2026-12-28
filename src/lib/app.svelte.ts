import {
	engine,
	type Connection,
	type Coverage,
	type Message,
	type Point,
	type Station
} from './engine.ts';
import { complete, type Settings } from './settings.ts';

/** What the whole interface shares: settings, stations and the state of the connections. */
class App {
	version = '';
	settings = $state.raw<Settings>(complete({}));
	/** Replaced at each change, never modified. */
	stations = $state.raw(new Map<string, Station>());
	/** By their id. Replaced at each change, as above. */
	messages = $state.raw(new Map<number, Message>());
	/** The points of the user, by name. Replaced at each change. */
	points = $state.raw(new Map<string, Point>());
	coverage = $state.raw<Coverage>({ testing: false });
	/** Whether the engine has a passcode. The engine never says which one. */
	passcode = $state(false);
	internet = $state.raw<Connection>({ state: 'off', since: 0 });
	tnc = $state.raw<Connection>({ state: 'off', since: 0 });
	/** When the position left the last time, or undefined. */
	beaconSent = $state<number>();
	/** Whether a packet sent now would leave. */
	readonly sends = $derived(
		[this.internet, this.tnc].some((c) => c.state === 'connected' && c.verified)
	);
	/** Whether Callstone knows where the TNC is. */
	readonly hasTnc = $derived(this.settings.tncLink !== 'tcp' || this.settings.tncHost !== '');
	/** What the user must do before anything can leave. */
	readonly missing = $derived(
		this.hasTnc && this.settings.tncLink !== 'mic' && this.settings.tncTransmit
			? undefined
			: !this.passcode
				? 'passcode'
				: !this.settings.transmit
					? 'transmit'
					: undefined
	);
	/** The clock for ages and countdowns. */
	now = $state(Date.now());
	#revision = 0;
	#messageRevision = 0;
	#points = '[]';

	async load() {
		const { version, settings, passcode } = await engine.load();
		this.passcode = passcode;
		this.version = version;
		this.settings = complete(settings);
	}

	async set(changes: Partial<Settings>) {
		this.settings = { ...this.settings, ...changes };
		await engine.save({ settings: this.settings });
	}

	async update() {
		const {
			revision,
			internet,
			tnc,
			stations,
			messageRevision,
			messages,
			points,
			coverage,
			beaconSent
		} = await engine.changes({
			after: this.#revision,
			afterMessages: this.#messageRevision
		});
		this.#revision = revision;
		this.#messageRevision = messageRevision;
		this.internet = internet;
		this.tnc = tnc;
		this.beaconSent = beaconSent;
		this.coverage = coverage;
		// The engine always gives them all. Equal ones must not wake up the map each second.
		const same = JSON.stringify(points);
		if (same !== this.#points) {
			this.#points = same;
			this.points = new Map(points.map((point) => [point.name, point]));
		}
		this.now = Date.now();
		if (stations.length) {
			// eslint-disable-next-line svelte/prefer-svelte-reactivity -- a plain copy, assigned below
			const all = new Map(this.stations);
			for (const station of stations) all.set(station.name, station);
			// The engine forgets the old ones without a word: see Radio.save.
			const oldest = this.now - this.settings.keepDays * 86_400_000;
			for (const [name, { heard }] of all) if (heard < oldest) all.delete(name);
			this.stations = all;
		}
		if (messages.length) {
			// eslint-disable-next-line svelte/prefer-svelte-reactivity -- a plain copy, assigned below
			const all = new Map(this.messages);
			for (const message of messages) all.set(message.id, message);
			this.messages = all;
		}
	}

	async setPasscode(value?: number) {
		await engine.passcode({ value });
		this.passcode = value !== undefined;
	}

	async read(peer: string) {
		await engine.read({ peer });
		await this.update();
	}

	async deleteConversation(peer: string) {
		await engine.deleteConversation({ peer });
		this.messages = new Map([...this.messages].filter(([, m]) => m.peer !== peer));
	}

	async clear() {
		await engine.clear();
		this.stations = new Map();
	}

	/** Asks the engine for news once a second, while the app is on the screen. Returns how to stop. */
	follow() {
		let timer: ReturnType<typeof setTimeout>;
		let stopped = false;
		const tick = async () => {
			if (!document.hidden) await this.update().catch(() => {});
			if (!stopped) timer = setTimeout(tick, 1000);
		};
		tick();
		return () => {
			stopped = true;
			clearTimeout(timer);
		};
	}
}

export const app = new App();
