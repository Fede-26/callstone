import type { Station } from './engine.ts';
import { t } from './i18n.ts';

/** Where to call a station: see www.aprs.org/info/freqspec.txt. */
export type Channel = {
	/** As a radio shows it, such as 145.600. */
	mhz: string;
	tone?: string;
	/** From the output to the input of a repeater. Missing if the station leaves the usual one. */
	shift?: string;
	/** The text without what is above. */
	rest: string;
};

/** The standard CTCSS tones, in Hz: packets leave out the decimals. */
const tones = [
	67, 69.3, 71.9, 74.4, 77, 79.7, 82.5, 85.4, 88.5, 91.5, 94.8, 97.4, 100, 103.5, 107.2, 110.9,
	114.8, 118.8, 123, 127.3, 131.8, 136.5, 141.3, 146.2, 151.4, 156.7, 159.8, 162.2, 165.5, 167.9,
	171.3, 173.8, 177.3, 179.9, 183.5, 186.2, 189.9, 192.8, 196.6, 199.5, 203.5, 206.5, 210.7, 218.1,
	225.7, 229.1, 233.6, 241.8, 250.3, 254.1
];

// Many put it after other words, so it counts anywhere, but only with its unit: a bare number can be anything.
const inText = /(?<![\d.])(\d{2,4}\.\d{1,4}) ?MHz/i;
const inName = /^(\d{3}\.\d{2,3})/;
const details = /^ ?(?:([tcd])(\d{3}|off)|([1l]750))?(?: ?([+-]\d{3}))?(?![\w.])/i;

function read(mhz: string, before: string, after: string): Channel {
	const [all, kind, number, burst, offset] = details.exec(after) ?? [''];
	const digits = mhz.split('.')[1];
	const channel: Channel = {
		mhz: digits.length < 3 ? Number(mhz).toFixed(3) : mhz,
		rest: `${before.trim()} ${after.slice(all.length).trim()}`.trim()
	};
	if (burst) channel.tone = '1750 Hz';
	else if (kind?.toLowerCase() === 'd') channel.tone = `DCS ${number}`;
	else if (kind && number.toLowerCase() !== 'off')
		channel.tone = `${(tones.find((n) => Math.floor(n) === Number(number)) ?? Number(number)).toFixed(1)} Hz`;
	// In steps of 10 kHz.
	if (offset)
		channel.shift = Number(offset)
			? `${offset[0]}${Math.abs(Number(offset)) / 100} MHz`
			: t('station.simplex');
	return channel;
}

export function channel(station: Station): Channel | undefined {
	const texts = [station.position?.comment, station.status];
	// The name of an object can be the frequency itself. Then the comment starts with the tone.
	const name = station.sender && inName.exec(station.name);
	if (name) return read(name[1], '', texts[0] ?? '');
	for (const text of texts) {
		const found = text && inText.exec(text);
		if (found)
			return read(found[1], text.slice(0, found.index), text.slice(found.index + found[0].length));
	}
}
