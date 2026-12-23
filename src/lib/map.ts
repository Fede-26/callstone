import { Map as MapLibre, setWorkerUrl, type StyleSpecification } from 'maplibre-gl';
import type * as GeoJSON from 'geojson';
import workerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?url';
import 'maplibre-gl/dist/maplibre-gl.css';
import { app } from './app.svelte.ts';

setWorkerUrl(workerUrl);

/** OpenFreeMap: no account and no key. See https://openfreemap.org. */
const styles = { light: 'positron', dark: 'dark', color: 'liberty' };

/** Whether the map has a dark background. */
export function isDark(): boolean {
	const { mapStyle, theme } = app.settings;
	if (mapStyle !== 'auto') return mapStyle === 'dark';
	return theme === 'system' ? matchMedia('(prefers-color-scheme: dark)').matches : theme === 'dark';
}

async function style(): Promise<StyleSpecification> {
	const { mapStyle } = app.settings;
	const name = styles[mapStyle === 'auto' ? (isDark() ? 'dark' : 'light') : mapStyle];
	const key = `map-style-${name}`;
	try {
		const answer = await fetch(`https://tiles.openfreemap.org/styles/${name}`, {
			signal: AbortSignal.timeout(6000)
		});
		if (!answer.ok) throw new Error(String(answer.status));
		const text = await answer.text();
		localStorage.setItem(key, text);
		return JSON.parse(text);
	} catch {
		// Without a network the stations still need a map to stand on, even an empty one.
		const saved = localStorage.getItem(key);
		if (saved) return JSON.parse(saved);
		return {
			version: 8,
			sources: {},
			layers: [
				{
					id: 'background',
					type: 'background',
					paint: { 'background-color': isDark() ? '#20211f' : '#eceae4' }
				}
			]
		};
	}
}

export type View = { center: [number, number]; zoom: number };

/** The view that shows the whole area, or Europe before the user chooses one. */
export function areaView(): View {
	const { latitude, longitude, radius } = app.settings;
	if (latitude === undefined || longitude === undefined) return { center: [10, 47], zoom: 3.5 };
	return { center: [longitude, latitude], zoom: Math.max(3, 14.2 - Math.log2(radius) - 0.4) };
}

/** Null if the page closed while the style was on its way. Without [interactive] the map ignores every gesture. */
export async function createMap(
	container: HTMLElement,
	view: View,
	interactive = true
): Promise<MapLibre | null> {
	const map = new MapLibre({
		container,
		style: await style(),
		...view,
		interactive,
		// MapLibre folds the compact credits at the first drag, so a map without gestures needs the plain ones.
		attributionControl: { compact: interactive },
		dragRotate: false,
		pitchWithRotate: false,
		maxPitch: 0
	});
	map.touchZoomRotate.disableRotation();
	if (!container.isConnected) {
		map.remove();
		return null;
	}
	await new Promise((ready) => map.once('style.load', ready));
	return container.isConnected ? map : null;
}

/** A circle on the ground as a polygon: circles of MapLibre have a size in pixels. */
export function circle(latitude: number, longitude: number, km: number): GeoJSON.Feature {
	const ring = Array.from({ length: 65 }, (_, i) => {
		const angle = (i / 64) * 2 * Math.PI;
		return [
			longitude + ((km / 111.32) * Math.sin(angle)) / Math.cos((latitude * Math.PI) / 180),
			latitude + (km / 111.32) * Math.cos(angle)
		];
	});
	return { type: 'Feature', properties: {}, geometry: { type: 'Polygon', coordinates: [ring] } };
}

/** The area that the others see when the position hides some digits: the engine cuts them in the same way. */
export function cell(latitude: number, longitude: number, hidden: number): GeoJSON.Feature {
	// In degrees: a tenth of a minute, a minute, ten minutes. An exact position has no area.
	const side = [0, 0.1, 1, 10][hidden] / 60;
	const edges = (value: number) => {
		const near = side ? Math.floor(Math.abs(value) / side) * side : Math.abs(value);
		return [near, near + side].map((edge) => (value < 0 ? -edge : edge));
	};
	const [y1, y2] = edges(latitude);
	const [x1, x2] = edges(longitude);
	const ring = [
		[x1, y1],
		[x2, y1],
		[x2, y2],
		[x1, y2],
		[x1, y1]
	];
	return { type: 'Feature', properties: {}, geometry: { type: 'Polygon', coordinates: [ring] } };
}
