/** Symbols are at half size up to the first zoom, and at full size from the second one. */
export const shrink = { from: 7, to: 10, least: 0.5 };

/** Side of a symbol on the map at full size, in pixels. */
const side = 32;

/** Which of the points, as [longitude, latitude], have symbols that touch at this zoom. Never at full size. */
export function crowded(points: [number, number][], zoom: number): boolean[] {
	if (zoom >= shrink.to) return points.map(() => false);
	const part = Math.max(0, (zoom - shrink.from) / (shrink.to - shrink.from));
	const reach = side * (shrink.least + (1 - shrink.least) * part);
	// Web Mercator, in units of [reach]: two symbols touch if both their distances are below 1.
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
	return places.map(([x, y], i) => {
		for (const dx of [0, -1, 1]) {
			for (const dy of [0, -1, 1]) {
				const cell = cells.get(key(Math.floor(x) + dx, Math.floor(y) + dy));
				const touches = (j: number) =>
					j !== i && Math.abs(places[j][0] - x) < 1 && Math.abs(places[j][1] - y) < 1;
				if (cell?.some(touches)) return true;
			}
		}
		return false;
	});
}
