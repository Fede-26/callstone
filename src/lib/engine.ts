import { registerPlugin } from '@capacitor/core';

/** Times are in milliseconds since 1970. Missing values are unknown. See Json.kt. */
export type Position = {
	latitude: number;
	longitude: number;
	symbol: string;
	comment: string;
	/** Digits hidden by the sender, from 0 to 4. */
	ambiguity: number;
	course?: number;
	speedKmh?: number;
	altitudeM?: number;
	status?: string;
};
export type Station = {
	name: string;
	/** The station that describes this object. Missing for a station. */
	sender?: string;
	heard: number;
	packets: number;
	raw: string;
	located?: number;
	status?: string;
	live: boolean;
	position?: Position;
};
export type Connection = { since: number } & (
	| { state: 'off' | 'connecting' }
	| { state: 'connected'; server: string }
	| { state: 'waiting'; reason: 'unreachable' | 'lost' | 'refused'; retry: number }
);
export type Changes = { revision: number; connection: Connection; stations: Station[] };

export type LogLine = { time: number; text: string };

/** The Kotlin side of the app: see EnginePlugin.kt. */
export interface Engine {
	load(): Promise<{ version: string; settings: Record<string, unknown> }>;
	save(options: { settings: Record<string, unknown> }): Promise<void>;
	listen(options: { on: boolean }): Promise<void>;
	reconnect(): Promise<void>;
	/** The stations that changed after a revision, or all of them from 0. */
	changes(options: { after: number }): Promise<Changes>;
	/** Points as [time, latitude, longitude], from the oldest. */
	track(options: { name: string }): Promise<{ points: [number, number, number][] }>;
	clear(): Promise<void>;
	/** The last events of the connections, from the oldest. */
	log(): Promise<{ lines: LogLine[] }>;
}

export const engine = registerPlugin<Engine>('Engine', {
	// In a desktop browser, used only for development, there is no Kotlin engine.
	web: () => import('./engine.browser.ts').then((m) => m.simulated)
});
