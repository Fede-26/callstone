import { expect, it } from 'vitest';
import type { Station } from './engine.ts';
import { channel } from './frequency.ts';

const station = (comment: string, more: Partial<Station> = {}): Station => ({
	name: 'N0CALL',
	heard: 0,
	packets: 1,
	raw: '',
	live: true,
	position: { latitude: 0, longitude: 0, symbol: '/r', comment, ambiguity: 0 },
	...more
});

it('reads the examples of the specification', () => {
	const read = (comment: string) => channel(station(comment));
	expect(read('146.52 MHz Enroute Alabama')).toEqual({ mhz: '146.520', rest: 'Enroute Alabama' });
	expect(read('146.82 MHz T107 AARC Repeater')).toEqual({
		mhz: '146.820',
		tone: '107.2 Hz',
		rest: 'AARC Repeater'
	});
	expect(read('146.805MHz D256 R25k Repeater')).toMatchObject({
		tone: 'DCS 256',
		rest: 'R25k Repeater'
	});
	expect(read('146.40 MHz T067 +100 Repeater')).toMatchObject({ tone: '67.0 Hz', shift: '+1 MHz' });
	expect(read('442.440MHz T107 -500 Repeater')).toMatchObject({ shift: '-5 MHz' });
	expect(read('145.600MHz C088 -060')).toEqual({
		mhz: '145.600',
		tone: '88.5 Hz',
		shift: '-0.6 MHz',
		rest: ''
	});
	expect(read('145.500MHz Toff -000 Net')).toEqual({
		mhz: '145.500',
		shift: 'Simplex',
		rest: 'Net'
	});
	expect(read('145.600MHz 1750 -060')).toMatchObject({ tone: '1750 Hz', shift: '-0.6 MHz' });
});

it('reads it from the name of an object and from the status', () => {
	const named = station('T107 +060 R25m text', { name: '147.105md', sender: 'N0CALL' });
	expect(channel(named)).toEqual({
		mhz: '147.105',
		tone: '107.2 Hz',
		shift: '+0.6 MHz',
		rest: 'R25m text'
	});
	expect(channel(station('', { status: 'QRV 433.500 mhz' }))).toMatchObject({ mhz: '433.500' });
});

it('leaves other text alone', () => {
	expect(channel(station('Tel 145.600, 12.5V'))).toBeUndefined();
	expect(channel(station('220/004g005t077'))).toBeUndefined();
	expect(channel(station('', { position: undefined }))).toBeUndefined();
	// Only the digits of the tone field, not the start of a word or of a longer number.
	expect(channel(station('145.6125MHz Test D12345'))).toEqual({
		mhz: '145.6125',
		rest: 'Test D12345'
	});
	expect(channel(station('145.600MHz D12345'))).toEqual({ mhz: '145.600', rest: 'D12345' });
});
