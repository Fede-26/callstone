import type { Point, Station } from './engine.ts';

/** In bytes: the room that an object leaves. See Points.kt. */
export const commentMax = 43;

/** Up to nine printable ASCII characters. */
export const nameOk = (name: string) => /^[ -~]{1,9}$/.test(name) && name === name.trim();

export type Clash =
	| { kind: 'station' | 'mine' }
	/** On the maps of the others the new point would take the place of this one. */
	| { kind: 'object'; sender: string; heard: number };

/** Who uses this name already, as far as Callstone heard. Capital letters make a difference, as in APRS. */
export function clash(
	name: string,
	me: string,
	stations: ReadonlyMap<string, Station>,
	points: ReadonlyMap<string, Point>
): Clash | undefined {
	const known = stations.get(name);
	if (known?.sender && known.sender !== me && known.live)
		return { kind: 'object', sender: known.sender, heard: known.heard };
	if (points.has(name)) return { kind: 'mine' };
	// The lists of APRS programs keep stations and objects together.
	if (name === me || (known && !known.sender)) return { kind: 'station' };
}
