/** Symbols are at half size up to the first zoom, and at full size from the second one. */
export const shrink = { from: 7, to: 10, least: 0.5 };

/** Side of a symbol on the map at full size, in pixels. */
const side = 32;

type Point = [longitude: number, latitude: number];

/** Finds the points closer than [reach] pixels to one of them, by its index, across and down. */
function finder(points: Point[], zoom: number, reach: number) {
	// Web Mercator, in units of [reach]: two points are close if both their distances are below 1.
	const world = (512 * 2 ** zoom) / reach;
	const places = points.map(([longitude, latitude]) => {
		const y = Math.asinh(Math.tan((latitude * Math.PI) / 180)) / (2 * Math.PI);
		return [(longitude / 360) * world, y * world];
	});
	// Only points of the same cell or of the ones around it can touch, so there is no need to compare them all.
	const cells = new Map<string, number[]>();
	const key = (x: number, y: number) => `${x} ${y}`;
	places.forEach(([x, y], i) => {
		const id = key(Math.floor(x), Math.floor(y));
		const cell = cells.get(id);
		if (cell) cell.push(i);
		else cells.set(id, [i]);
	});
	return function* (i: number) {
		const [x, y] = places[i];
		for (const dx of [0, -1, 1]) {
			for (const dy of [0, -1, 1]) {
				for (const j of cells.get(key(Math.floor(x) + dx, Math.floor(y) + dy)) ?? []) {
					if (j !== i && Math.abs(places[j][0] - x) < 1 && Math.abs(places[j][1] - y) < 1) yield j;
				}
			}
		}
	};
}

/** Which of the points have symbols that touch at this zoom. Never at full size. */
export function crowded(points: Point[], zoom: number): boolean[] {
	if (zoom >= shrink.to) return points.map(() => false);
	const part = Math.max(0, (zoom - shrink.from) / (shrink.to - shrink.from));
	const close = finder(points, zoom, side * (shrink.least + (1 - shrink.least) * part));
	return points.map((_, i) => !close(i).next().done);
}

/** Below this distance in pixels a symbol at full size hides too much of another one. */
const hides = 20;

/** Length of the lines of an arc, in pixels, while there is room. */
export const leg = 64;

/** The place of one station in an arc: [angle] in degrees from the top, clockwise, and [radius] in pixels. */
export type Slot = { name: string; centre: Point; angle: number; radius: number };

/** Opens an arc for the stations that hide each other at full size. The others are not in the answer. */
export function fan(stations: { name: string; point: Point }[], zoom: number): Slot[] {
	if (zoom < shrink.to) return [];
	// By name, so that a new packet does not change the places.
	const sorted = stations.toSorted((a, b) => (a.name < b.name ? -1 : 1));
	const close = finder(
		sorted.map((s) => s.point),
		zoom,
		hides
	);
	const taken = new Set<number>();
	return sorted.flatMap((_, i) => {
		if (taken.has(i)) return [];
		const group = [i, ...close(i)].filter((j) => !taken.has(j)).sort((a, b) => a - b);
		if (group.length < 2) return [];
		group.forEach((j) => taken.add(j));
		const mean = (axis: 0 | 1) =>
			group.reduce((sum, j) => sum + sorted[j].point[axis], 0) / group.length;
		const centre: Point = [mean(0), mean(1)];
		// Room for the names too, until the arc becomes a whole circle. Then the circle grows.
		const step = Math.min(56, 360 / group.length);
		const radius = Math.max(leg, (side + 6) / 2 / Math.sin((step * Math.PI) / 360));
		return group.map((j, n) => ({
			name: sorted[j].name,
			centre,
			angle: (n - (group.length - 1) / 2) * step,
			radius
		}));
	});
}

/** From the centre of the arc to the symbol, in pixels, right and down. */
export function offset({ angle, radius }: Slot): [number, number] {
	const a = (angle * Math.PI) / 180;
	return [Math.round(radius * Math.sin(a)), Math.round(-radius * Math.cos(a))];
}
