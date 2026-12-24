import { expect, test } from 'vitest';
import { loudness } from './loudness.ts';

test('shows how loud the radio is', () => {
	expect(loudness(0)).toEqual({ width: 0, verdict: 'low' });
	expect(loudness(1)).toEqual({ width: 0, verdict: 'low' });
	expect(loudness(10)).toEqual({ width: 50, verdict: 'good' });
	expect(loudness(100)).toEqual({ width: 100, verdict: 'high' });
});
