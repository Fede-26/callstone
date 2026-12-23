import type { Message } from './engine.ts';
import { t } from './i18n.ts';

/** The limit of APRS for the text of a message, in bytes of UTF-8: see Messages.kt. */
export const maxBytes = 67;
export const addressee = /^[A-Z0-9][A-Z0-9-]{0,8}$/;

export const bytes = (text: string) => new TextEncoder().encode(text).length;

/** APRS uses these characters to delimit the parts of a packet. */
export const writable = (text: string) => text.replace(/[|~{]/g, '').replace(/\s+/g, ' ');

export const received = (m: Message) => m.state === 'unread' || m.state === 'read';
/** How far a message of the user went. Empty for a received one. */
export const progress = (m: Message) =>
	m.state === 'unread' || m.state === 'read' ? '' : t(`messages.${m.state}`);
/** The icon of the state of a message of the user. */
export const mark = (m: Message) =>
	failed(m) ? 'x' : m.state === 'delivered' ? 'checks' : m.state === 'sent' ? 'check' : 'clock';
export const failed = (m: Message) =>
	m.state === 'unanswered' || m.state === 'expired' || m.state === 'rejected';

export type Conversation = { peer: string; last: Message; unread: number };

/** One conversation for each station, from the most recent. */
export function conversations(messages: Iterable<Message>): Conversation[] {
	const all = new Map<string, Conversation>();
	for (const m of messages) {
		const known = all.get(m.peer);
		all.set(m.peer, {
			peer: m.peer,
			last: known && known.last.id > m.id ? known.last : m,
			unread: (known?.unread ?? 0) + (m.state === 'unread' ? 1 : 0)
		});
	}
	return [...all.values()].sort((a, b) => b.last.id - a.last.id);
}
