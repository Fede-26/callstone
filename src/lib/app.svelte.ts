import { engine, type Connection, type Station } from './engine.ts';
import { complete, type Settings } from './settings.ts';

/** What the whole interface shares: settings, stations and the state of the connection. */
class App {
	version = '';
	settings = $state.raw<Settings>(complete({}));
	/** Replaced at each change, never modified. */
	stations = $state.raw(new Map<string, Station>());
	connection = $state.raw<Connection>({ state: 'off', since: 0 });
	/** The clock for ages and countdowns. */
	now = $state(Date.now());
	#revision = 0;

	async load() {
		const { version, settings } = await engine.load();
		this.version = version;
		this.settings = complete(settings);
	}

	async set(changes: Partial<Settings>) {
		this.settings = { ...this.settings, ...changes };
		await engine.save({ settings: this.settings });
	}

	async update() {
		const { revision, connection, stations } = await engine.changes({ after: this.#revision });
		this.#revision = revision;
		this.connection = connection;
		this.now = Date.now();
		if (stations.length) {
			// eslint-disable-next-line svelte/prefer-svelte-reactivity -- a plain copy, assigned below
			const all = new Map(this.stations);
			for (const station of stations) all.set(station.name, station);
			this.stations = all;
		}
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
