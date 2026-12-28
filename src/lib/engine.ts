import { registerPlugin, type PluginListenerHandle } from '@capacitor/core';
import type { Mode } from './settings.ts';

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
	/** When the radio heard it. Missing if it never did. */
	onAir?: number;
	position?: Position;
};
/** A place that the user shows to everyone, as an APRS object. See Points.kt. */
export type Point = {
	name: string;
	latitude: number;
	longitude: number;
	symbol: string;
	comment: string;
	until: number;
	/** When it left the last time. Missing if nobody received it yet. */
	sent?: number;
	/** The user removed it before its end. It stays here until its removal leaves. */
	removed: boolean;
	/** The station that took the name, and is now responsible for it. */
	owner?: string;
};
export type Connection = { since: number } & (
	| { state: 'off' | 'connecting' }
	/** The other side takes our packets only if it is verified. */
	| { state: 'connected'; server: string; verified: boolean }
	| { state: 'waiting'; reason: 'unreachable' | 'lost' | 'refused'; retry: number }
);
/** Received: unread, read. Written: the others, see Messages.kt. */
export type Message = {
	id: number;
	peer: string;
	text: string;
	time: number;
	attempts: number;
	state:
		'unread' | 'read' | 'queued' | 'sent' | 'delivered' | 'rejected' | 'unanswered' | 'expired';
};
/** The ways to the other stations: APRS-IS, and the radio through a TNC. */
export type Line = 'internet' | 'tnc';
export type Changes = Record<Line, Connection> & {
	revision: number;
	stations: Station[];
	messageRevision: number;
	messages: Message[];
	points: Point[];
	coverage: Coverage;
	/** When the position left the last time. */
	beaconSent?: number;
};

/** A packet as it arrived or left, on the radio or on APRS-IS. */
export type Heard = {
	id: number;
	time: number;
	onAir: boolean;
	sent: boolean;
	text: string;
	/** Who brought this packet of the user from the radio to APRS-IS. */
	gateway?: string;
};
/** Whether a gateway hears the radio of the user: the last one that did, and when the last test had no answer. */
export type Coverage = { testing: boolean; gateway?: string; heard?: number; silent?: number };
/** A TNC on Bluetooth near the phone. [signal] is in dBm. */
export type Tnc = { address: string; name: string; signal: number; paired: boolean };
export type LogLine = { time: number; text: string };

/** The Kotlin side of the app: see EnginePlugin.kt. */
export interface Engine {
	/** [passcode] only says whether there is one. */
	load(): Promise<{ version: string; settings: Record<string, unknown>; passcode: boolean }>;
	save(options: { settings: Record<string, unknown> }): Promise<void>;
	listen(options: { line: Line; on: boolean }): Promise<void>;
	reconnect(options: { line: Line }): Promise<void>;
	/** The TNCs on Bluetooth near the phone, from the strongest. It takes some seconds. */
	search(): Promise<{ tncs: Tnc[]; problem?: 'permission' | 'off' | 'failed' }>;
	/** What changed after a revision, or everything from 0. */
	changes(options: { after: number; afterMessages: number }): Promise<Changes>;
	/** Points as [time, latitude, longitude], from the oldest. */
	track(options: { name: string }): Promise<{ points: [number, number, number][] }>;
	clear(): Promise<void>;
	/** The last events of the connections, from the oldest. */
	log(): Promise<{ lines: LogLine[] }>;
	/** The packets after the one with this id, from the oldest. See Packets.kt. */
	packets(options: { after: number }): Promise<{ packets: Heard[] }>;
	/** The peak of the sound from the radio in the last half second, from 0 to 100. Only with an audio cable. */
	level(): Promise<{ level: number }>;
	/** Without a value, forgets the passcode. */
	passcode(options: { value?: number }): Promise<void>;
	/** Queues a message. The engine sends it, and repeats it until the acknowledgement. */
	write(options: { to: string; text: string }): Promise<void>;
	retry(options: { id: number }): Promise<void>;
	read(options: { peer: string }): Promise<void>;
	deleteConversation(options: { peer: string }): Promise<void>;
	/** Asks for the exact position, also with the screen off. */
	allowLocation(): Promise<{ allowed: boolean }>;
	/** Whether Android lets the app work with the screen off. With [ask], it first asks the user. */
	battery(options: { ask: boolean }): Promise<{ unrestricted: boolean }>;
	/** Sends the position once, without [hidden] digits. False if no line accepts packets now. */
	locate(options: {
		latitude: number;
		longitude: number;
		hidden: number;
		/** For the symbol, unless the user chose one. */
		mode: Mode;
	}): Promise<{ sent: boolean }>;
	/** Shows a point to everyone, for a [time] in milliseconds up to a day. One with the same name takes its place. */
	mark(options: {
		name: string;
		latitude: number;
		longitude: number;
		symbol: string;
		comment: string;
		time: number;
	}): Promise<void>;
	/** Sends a status only on the radio, and looks for it on APRS-IS for a minute. It needs tncTest. */
	test(): Promise<{ started: boolean }>;
	unmark(options: { name: string }): Promise<void>;
	/** The user tapped the notification of a message. */
	addListener(
		event: 'conversation',
		listener: (data: { peer: string }) => void
	): Promise<PluginListenerHandle>;
}

export const engine = registerPlugin<Engine>('Engine', {
	// In a desktop browser, used only for development, there is no Kotlin engine.
	web: () => import('./engine.browser.ts').then((m) => m.simulated)
});
