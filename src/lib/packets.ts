import type { Heard } from './engine.ts';

/** What Packets.kt keeps for each way. */
const size = 1000;

/** Adds the new packets, which come from the oldest, to [known], which starts from the newest. */
export function join(known: Heard[], fresh: Heard[]): Heard[] {
	const left = { radio: size, internet: size };
	return [...fresh.toReversed(), ...known].filter(
		(p) => left[p.onAir ? 'radio' : 'internet']-- > 0
	);
}
