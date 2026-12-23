import { expect, it } from 'vitest';
import { crowded, fan, offset } from './crowd.ts';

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

it('opens an arc for stations in the same place', () => {
	const at = (name: string, longitude: number) => ({
		name,
		point: [longitude, 48] as [number, number]
	});
	const same = [at('C', 2), at('A', 2), at('B', 2), at('D', 2.5)];
	expect(fan(same, 9.9)).toEqual([]);
	const arc = fan(same, 18);
	expect(arc.map((s) => [s.name, s.angle])).toEqual([
		['A', -56],
		['B', 0],
		['C', 56]
	]);
	expect(arc.map(offset)).toEqual([
		[-53, -36],
		[0, -64],
		[53, -36]
	]);
	// 0.001 degrees are 1.5 pixels at zoom 10, and 23 at zoom 14.
	const close = [at('A', 2), at('B', 2.001)];
	expect(fan(close, 10)).toHaveLength(2);
	expect(fan(close, 14)).toEqual([]);
});

it('keeps the symbols of a large arc apart, each in one arc', () => {
	const many = Array.from({ length: 30 }, (_, i) => ({
		name: `N${i}`,
		point: [2, 48] as [number, number]
	}));
	const places = fan(many, 15).map(offset);
	expect(places).toHaveLength(30);
	for (const [i, a] of places.entries())
		for (const b of places.slice(i + 1))
			expect(Math.hypot(a[0] - b[0], a[1] - b[1])).toBeGreaterThan(32);
	// A row where each hides the next one.
	const row = many.map((s, i) => ({ ...s, point: [2 + i * 0.001, 48] as [number, number] }));
	const names = fan(row, 13).map((s) => s.name);
	expect(new Set(names).size).toBe(names.length);
});
