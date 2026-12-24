import { expect, test } from 'vitest';
import type { Point, Station } from './engine.ts';
import { clash, nameOk } from './points.ts';

test('names have from one to nine ASCII characters', () => {
	expect(['A', 'WATER 1', '123456789', '#!/~'].every(nameOk)).toBe(true);
	expect(['', '1234567890', ' A', 'A ', 'ACQUÀ', '💧'].some(nameOk)).toBe(false);
});

test('finds who uses a name already', () => {
	const station = (name: string, more: Partial<Station> = {}): [string, Station] => [
		name,
		{ name, heard: 5, packets: 1, raw: '', live: true, ...more }
	];
	const stations = new Map([
		station('N1CALL'),
		station('WATER', { sender: 'N1CALL' }),
		station('OLD', { sender: 'N1CALL', live: false }),
		station('MINE', { sender: 'N0CALL' }),
		station('LOST', { sender: 'N1CALL' })
	]);
	const points = new Map(['MINE', 'LOST'].map((name) => [name, { name } as Point]));
	const find = (name: string) => clash(name, 'N0CALL', stations, points);
	expect(find('WATER')).toEqual({ kind: 'object', sender: 'N1CALL', heard: 5 });
	expect(find('LOST')?.kind).toBe('object');
	expect(find('MINE')).toEqual({ kind: 'mine' });
	expect(find('N1CALL')).toEqual({ kind: 'station' });
	expect(find('N0CALL')).toEqual({ kind: 'station' });
	for (const free of ['OLD', 'water', 'NEW']) expect(find(free)).toBeUndefined();
});
