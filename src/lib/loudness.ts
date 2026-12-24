/** How to show a peak from 0 to 100. The bar covers 40 dB, as the ear and the modem care about ratios. */
export function loudness(peak: number) {
	const width = peak < 1 ? 0 : 100 + 50 * Math.log10(peak / 100);
	// At the maximum the sound card cuts the tones. Very low, its own noise covers them.
	const verdict = peak < 3 ? 'low' : peak < 95 ? 'good' : 'high';
	return { width, verdict } as const;
}
