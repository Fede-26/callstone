import { expect, it } from 'vitest';
import { crowded } from './crowd.ts';

it('finds the symbols that touch, by zoom', () => {
	// The first two are 0.1 degrees apart: 13 pixels at zoom 6.5, 73 at zoom 9.
	const points: [number, number][] = [
		[2, 48],
		[2.1, 48],
		[5, 48]
	];
	expect(crowded(points, 6.5)).toEqual([true, true, false]);
	expect(crowded(points, 9)).toEqual([false, false, false]);
});

it('never finds any at full size', () => {
	const points: [number, number][] = [
		[2, 48],
		[2, 48]
	];
	expect(crowded(points, 9.9)).toEqual([true, true]);
	expect(crowded(points, 10)).toEqual([false, false]);
});

it('agrees with the comparison of every pair', () => {
	const points = Array.from({ length: 300 }, (_, i): [number, number] => [
		-3 + ((i * 7919) % 1000) / 100,
		-5 + ((i * 104729) % 997) / 100
	]);
	const zoom = 6;
	const y = (latitude: number) => Math.asinh(Math.tan((latitude * Math.PI) / 180)) / (2 * Math.PI);
	const pixels = 512 * 2 ** zoom;
	const slow = points.map((a, i) =>
		points.some(
			(b, j) =>
				i !== j &&
				(Math.abs(a[0] - b[0]) / 360) * pixels < 16 &&
				Math.abs(y(a[1]) - y(b[1])) * pixels < 16
		)
	);
	expect(new Set(slow).size).toBe(2);
	expect(crowded(points, zoom)).toEqual(slow);
});
