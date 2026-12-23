import { expect, test } from 'vitest';
import type { Message } from './engine.ts';
import { bytes, conversations, writable } from './messages.ts';

const message = (id: number, peer: string, state: Message['state']): Message => ({
	id,
	peer,
	state,
	text: `Text ${id}`,
	time: id,
	attempts: 0
});

test('groups the messages by station, from the most recent', () => {
	const list = conversations([
		message(1, 'N1CALL', 'unread'),
		message(3, 'N1CALL', 'unread'),
		message(2, 'N2CALL', 'delivered'),
		message(4, 'N2CALL', 'read')
	]);
	expect(list.map((c) => [c.peer, c.last.id, c.unread])).toEqual([
		['N2CALL', 4, 0],
		['N1CALL', 3, 2]
	]);
});

test('counts bytes and removes the characters that APRS reserves', () => {
	expect(bytes('perché')).toBe(7);
	expect(writable('a|b~c{d\ne')).toBe('abcd e');
});
