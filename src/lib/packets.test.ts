import { expect, test } from 'vitest';
import { join } from './packets.ts';

const packet = (id: number, onAir: boolean) => ({ id, time: 0, onAir, sent: false, text: '' });

test('puts the new packets first and keeps those of the radio', () => {
	const internet = Array.from({ length: 1005 }, (_, i) => packet(i + 2, false));
	const joined = join([packet(1, true)], internet);
	expect(joined.length).toBe(1001);
	expect(joined[0].id).toBe(1006);
	expect(joined.at(-1)!.id).toBe(1);
});
