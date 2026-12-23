import { has, t } from './i18n.ts';
import data from './symbols.json' with { type: 'json' };

/** A path of an icon, on a 24 by 24 grid. Lines are 2 wide, unless a number comes first. */
export type Path = string | [width: number, path: string];

const icons = data.icons as unknown as Record<string, Path[]>;
const tables = [data.primary, data.alternate] as unknown as Record<
	string,
	[icon: string, category: Category]
>[];

const colors = {
	digipeater: '#2c7a45',
	repeater: '#97590f',
	network: '#4b5f9e',
	weather: '#2f7f86',
	vehicle: '#1d5c6e',
	person: '#7a5594',
	air: '#3f74b5',
	water: '#22708f',
	place: '#5e6b3c',
	emergency: '#b23b32',
	other: '#66645f'
};
export type Category = keyof typeof colors;
export const categories = Object.keys(colors) as Category[];

/** Left out of static/aprs-symbols: they are trademarks. */
const missing = ['/M', '/Z', '\\K'];

/** An APRS symbol is a table and a code. Any table other than / and \ is the alternate one with a character on top. */
export function describe(symbol: string) {
	const [table, code] = symbol;
	const alternate = table === '/' ? 0 : 1;
	const [icon, category] = tables[alternate][code] ?? (['point', 'other'] as const);
	const key = `symbol.${icon}`;
	const index = code.charCodeAt(0) - 33;
	return {
		paths: icons[icon],
		color: colors[category],
		overlay: table === '/' || table === '\\' ? '' : table,
		key,
		name: has(key) ? t(key) : symbol,
		/** Where the original drawing is, in a sheet of 16 columns: undefined if there is none. */
		original: missing.includes('/\\'[alternate] + code)
			? undefined
			: { sheet: alternate, column: index % 16, row: Math.floor(index / 16) }
	};
}

/**
 * Every symbol with a meaning, by icon. Many symbols share an icon of Callstone, while the original drawings
 * all differ: [apart] keeps each symbol on its own.
 */
export function legend(apart: boolean) {
	const entries = new Map<
		string,
		{ category: Category; key: string; name: string; symbols: string[] }
	>();
	tables.forEach((table, alternate) => {
		for (const [code, [icon, category]] of Object.entries(table)) {
			const symbol = '/\\'[alternate] + code;
			const id = apart ? symbol : `${icon} ${category}`;
			const known = entries.get(id);
			if (known) {
				known.symbols.push(symbol);
				continue;
			}
			const { key, name } = describe(symbol);
			entries.set(id, { category, key, name, symbols: [symbol] });
		}
	});
	return [...entries.values()];
}

export const sheet = (n: number) => `/aprs-symbols/${n}.png`;

const sheets = new Map<number, Promise<HTMLImageElement>>();
function loadSheet(n: number) {
	let image = sheets.get(n);
	if (!image) {
		image = new Promise((done, fail) => {
			const element = new Image();
			element.onload = () => done(element);
			element.onerror = fail;
			element.src = sheet(n);
		});
		sheets.set(n, image);
	}
	return image;
}

/** Side of the picture for the map, in pixels of a normal screen. It leaves room for the overlay. */
const side = 44;

/** A symbol as a picture, for the map. The list draws the same things in Mark.svelte. */
export async function picture(symbol: string, set: string, ratio: number): Promise<ImageData> {
	const { paths, color, overlay, original } = describe(symbol);
	const canvas = document.createElement('canvas');
	canvas.width = canvas.height = Math.round(side * ratio);
	const c = canvas.getContext('2d')!;
	c.scale(canvas.width / side, canvas.height / side);
	if (set === 'original' && original) {
		const cell = (code: { column: number; row: number }) =>
			[code.column * 64, code.row * 64, 64, 64, 6, 6, 32, 32] as const;
		c.drawImage(await loadSheet(original.sheet), ...cell(original));
		if (overlay) {
			const index = overlay.charCodeAt(0) - 33;
			c.drawImage(await loadSheet(2), ...cell({ column: index % 16, row: Math.floor(index / 16) }));
		}
	} else {
		c.fillStyle = color;
		c.strokeStyle = '#fff';
		c.lineWidth = 2;
		c.shadowColor = '#0006';
		c.shadowBlur = 3 * ratio;
		c.beginPath();
		c.roundRect(6, 6, 32, 32, 11);
		c.fill();
		c.shadowColor = 'transparent';
		c.stroke();
		c.save();
		c.translate(12, 12);
		c.scale(20 / 24, 20 / 24);
		c.lineCap = c.lineJoin = 'round';
		for (const path of paths) {
			const [width, d] = typeof path === 'string' ? [2, path] : path;
			c.lineWidth = width;
			c.stroke(new Path2D(d));
		}
		c.restore();
		if (overlay) {
			c.fillStyle = '#fff';
			c.beginPath();
			c.roundRect(27, 27, 16, 16, 7);
			c.fill();
			c.fillStyle = '#1b1c1a';
			c.font = '700 12px ui-monospace, monospace';
			c.textAlign = 'center';
			c.textBaseline = 'middle';
			c.fillText(overlay, 35, 35.5);
		}
	}
	return c.getImageData(0, 0, canvas.width, canvas.height);
}
