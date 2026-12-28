<script lang="ts" module>
	import type { View } from '#lib/map.ts';
	/** Where the map was, to find it again after a visit to another section. */
	let last: (View & { area: string }) | undefined;
</script>

<script lang="ts">
	import { resolve } from '$app/paths';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';
	import { untrack } from 'svelte';
	import type * as GeoJSON from 'geojson';
	import type { ExpressionSpecification, GeoJSONSource, Map as MapLibre } from 'maplibre-gl';
	import { app } from '#lib/app.svelte.ts';
	import { crowded, fan, leg, offset, shrink, type Slot } from '#lib/crowd.ts';
	import { engine } from '#lib/engine.ts';
	import { age, fromCentre } from '#lib/format.ts';
	import { t } from '#lib/i18n.ts';
	import { areaView, circle, createMap, isDark } from '#lib/map.ts';
	import Mark from '#lib/Mark.svelte';
	import { describe, picture } from '#lib/symbols.ts';

	const { settings } = app;
	const area = `${settings.latitude} ${settings.longitude} ${settings.radius}`;
	let map = $state.raw<MapLibre>();
	/** A long press chose a place, and the finger is still down. */
	let holding = $state(false);
	let selected = $state(page.url.searchParams.get('station'));
	const station = $derived(selected ? app.stations.get(selected) : undefined);

	const isDot: ExpressionSpecification = ['boolean', ['feature-state', 'dot'], false];
	const OLD = 30 * 60_000;
	/** Once a minute is enough to let the old ones go. Apart, or each second would load all the stations again. */
	const minute = $derived(Math.floor(app.now / 60_000) * 60_000);
	const features = $derived.by((): GeoJSON.FeatureCollection<GeoJSON.Point> => {
		const { mapAge, objects, symbols } = settings;
		const limit = mapAge ? minute - mapAge * 3_600_000 : 0;
		return {
			type: 'FeatureCollection',
			features: [...app.stations.values()].flatMap((s) => {
				if (!s.position || !s.live || (s.sender && !objects && !app.points.has(s.name))) return [];
				if (s.located! < limit && s.name !== selected) return [];
				const { longitude, latitude, symbol } = s.position;
				return {
					type: 'Feature' as const,
					properties: {
						name: s.name,
						icon: `${symbols} ${symbol}`,
						color: describe(symbol).color,
						opacity: minute - s.located! > OLD ? 0.55 : 1,
						// Lower numbers are drawn first, so the latest stay on top.
						order: s.located! / 60_000
					},
					geometry: { type: 'Point' as const, coordinates: [longitude, latitude] }
				};
			})
		};
	});
	const count = $derived(features.features.length);
	const pointOf = (f: (typeof features)['features'][number]) =>
		f.geometry.coordinates as [number, number];

	/** In quarters, so that a pinch does not compare the stations at each frame. */
	let zoom = $state(shrink.to);
	const near = $derived(crowded(features.features.map(pointOf), zoom));

	/** Where the stations that hide each other go. As text, so that the map loads them again only if it changes. */
	const arcs = $derived(
		JSON.stringify(
			fan(
				features.features.map((f) => ({ name: f.properties!.name, point: pointOf(f) })),
				zoom
			)
		)
	);
	const slots = $derived(new Map((JSON.parse(arcs) as Slot[]).map((s) => [s.name, s])));
	const placed = $derived.by((): typeof features => ({
		...features,
		features: features.features.map((f) => {
			const slot = slots.get(f.properties!.name);
			const [x, y] = slot ? offset(slot) : [0, 0];
			// Under the symbol, or away from the line of its arc. In units of the size of the text.
			const under = slot && Math.abs(slot.angle) <= 90 ? -2.7 : 1.6;
			return {
				...f,
				properties: { ...f.properties, offset: [x, y], label: [x / 12, y / 12 + under] },
				geometry: slot ? { type: 'Point', coordinates: slot.centre } : f.geometry
			};
		})
	}));

	function open(container: HTMLElement) {
		// Without untrack each new packet would build the map again.
		const asked = untrack(() => (selected ? app.stations.get(selected)?.position : undefined));
		const view: View = asked
			? { center: [asked.longitude, asked.latitude], zoom: 11 }
			: last?.area === area
				? last
				: areaView();
		let closed = false;
		createMap(container, view).then((ready) => {
			if (!ready || closed) return ready?.remove();
			prepare(ready);
			map = ready;
		});
		return () => {
			closed = true;
			if (!map) return;
			last = { center: map.getCenter().toArray(), zoom: map.getZoom(), area };
			map.remove();
		};
	}

	/** To the form of a new point in this place. */
	function mark(place?: { lng: number; lat: number }) {
		if (!map) return;
		const { lng, lat } = place ?? map.getCenter().wrap();
		const query = `latitude=${lat.toFixed(5)}&longitude=${lng.toFixed(5)}&zoom=${map.getZoom().toFixed(2)}`;
		// eslint-disable-next-line svelte/no-navigation-without-resolve -- resolved, with parameters
		goto(`${resolve('/point')}?${query}`);
	}

	/** From an arc to one of its symbols, with a white border to stand out on any map. */
	function line(ratio: number): ImageData {
		const [width, height] = [4 * ratio, leg * ratio];
		const context = new OffscreenCanvas(width, height).getContext('2d')!;
		context.fillStyle = '#fff';
		context.fillRect(0, 0, width, height);
		context.fillStyle = '#1d7f9c';
		context.fillRect(ratio, 0, 2 * ratio, height);
		return context.getImageData(0, 0, width, height);
	}

	function prepare(map: MapLibre) {
		const ratio = Math.min(3, Math.ceil(devicePixelRatio));
		map.setMissingStyleImageResolver(async (id) => {
			const [set, symbol] = id.split(' ');
			if (!symbol || map.hasImage(id)) return;
			const image = await picture(symbol, set, ratio);
			if (!map.hasImage(id)) map.addImage(id, image, { pixelRatio: ratio });
		});
		const empty: GeoJSON.FeatureCollection = { type: 'FeatureCollection', features: [] };
		map.addSource('area', {
			type: 'geojson',
			data: circle(settings.latitude!, settings.longitude!, settings.radius)
		});
		map.addSource('track', { type: 'geojson', data: empty });
		map.addSource('stations', { type: 'geojson', data: empty, promoteId: 'name' });
		// The names have their own source: without a network their letters are missing, and the symbols still show.
		map.addSource('names', { type: 'geojson', data: empty, promoteId: 'name' });
		map.addSource('arcs', { type: 'geojson', data: empty });
		map.addSource('selected', { type: 'geojson', data: empty });
		map.addSource('here', { type: 'geojson', data: empty });
		map.addLayer({
			id: 'area',
			type: 'line',
			source: 'area',
			paint: { 'line-color': '#1d7f9c', 'line-opacity': 0.5, 'line-dasharray': [3, 3] }
		});
		map.addLayer({
			id: 'track',
			type: 'line',
			source: 'track',
			layout: { 'line-join': 'round', 'line-cap': 'round' },
			paint: { 'line-color': '#c2542d', 'line-width': 4, 'line-opacity': 0.85 }
		});
		map.addLayer({
			id: 'accuracy',
			type: 'fill',
			source: 'here',
			filter: ['==', ['geometry-type'], 'Polygon'],
			paint: { 'fill-color': '#2f6fed', 'fill-opacity': 0.15 }
		});
		// A picture of the line, turned, instead of a line: it keeps its length while the user zooms.
		map.addImage('leg', line(ratio), { pixelRatio: ratio });
		map.addLayer({
			id: 'legs',
			type: 'symbol',
			source: 'arcs',
			layout: {
				'icon-image': 'leg',
				'icon-anchor': 'bottom',
				'icon-rotate': ['get', 'angle'],
				'icon-size': ['/', ['get', 'radius'], leg],
				'icon-allow-overlap': true,
				// Otherwise the names close to a line would disappear.
				'icon-ignore-placement': true
			}
		});
		map.addLayer({
			id: 'pins',
			type: 'circle',
			source: 'arcs',
			paint: {
				'circle-color': '#1d7f9c',
				'circle-radius': 4,
				'circle-stroke-color': '#fff',
				'circle-stroke-width': 1.5
			}
		});
		const readZoom = () => (zoom = Math.round(map.getZoom() * 4) / 4);
		readZoom();
		map.on('zoom', readZoom);
		// Dots and symbols are both always there, and the state of a station tells which one shows. A filter would
		// load all the stations again while the user zooms.
		const shown = (when: ExpressionSpecification): ExpressionSpecification => [
			'case',
			when,
			['get', 'opacity'],
			0
		];
		map.addLayer({
			id: 'dots',
			type: 'circle',
			source: 'stations',
			layout: { 'circle-sort-key': ['get', 'order'] },
			paint: {
				'circle-color': ['get', 'color'],
				'circle-radius': 5,
				'circle-stroke-color': '#fff',
				'circle-stroke-width': 1.5,
				'circle-opacity': shown(isDot),
				'circle-stroke-opacity': shown(isDot)
			}
		});
		map.addLayer({
			id: 'stations',
			type: 'symbol',
			source: 'stations',
			layout: {
				'icon-image': ['get', 'icon'],
				'icon-size': ['interpolate', ['linear'], ['zoom'], shrink.from, shrink.least, shrink.to, 1],
				'icon-offset': ['get', 'offset'],
				'icon-allow-overlap': true,
				'symbol-sort-key': ['get', 'order']
			},
			paint: { 'icon-opacity': shown(['!', isDot]) }
		});
		if (settings.mapLabels) {
			map.addLayer({
				id: 'names',
				type: 'symbol',
				source: 'names',
				minzoom: 8,
				layout: {
					'text-field': ['get', 'name'],
					'text-font': ['Noto Sans Regular'],
					'text-size': 12,
					'text-offset': ['get', 'label'],
					'text-anchor': 'top'
				},
				paint: {
					'text-opacity': ['case', isDot, 0, 1],
					'text-color': isDark() ? '#f6f5f2' : '#1b1c1a',
					'text-halo-color': isDark() ? '#20211f' : '#fff',
					'text-halo-width': 1.5
				}
			});
		}
		// The selected station, at full size above all the others.
		map.addLayer({
			id: 'selected',
			type: 'symbol',
			source: 'selected',
			layout: {
				'icon-image': ['get', 'icon'],
				'icon-offset': ['get', 'offset'],
				'icon-allow-overlap': true,
				// Otherwise it would hide its own name.
				'icon-ignore-placement': true
			}
		});
		// Above the stations: the symbol of the user, in the same place, would hide it. A tap still finds them.
		map.addLayer({
			id: 'here',
			type: 'circle',
			source: 'here',
			filter: ['==', ['geometry-type'], 'Point'],
			paint: {
				'circle-color': '#2f6fed',
				'circle-radius': 7,
				'circle-stroke-color': '#fff',
				'circle-stroke-width': 3
			}
		});
		// A long press, or the right button of a mouse.
		map.on('contextmenu', ({ lngLat, originalEvent }) => {
			const place = lngLat.wrap();
			// MapLibre makes this event by itself for a finger, which is still down.
			if (originalEvent.isTrusted) return mark(place);
			// The form must not open under the finger: the same press would select one of its fields.
			holding = true;
			const lift = new AbortController();
			for (const end of ['touchend', 'touchcancel']) {
				addEventListener(
					end,
					(event) => {
						lift.abort();
						holding = false;
						// Without this the phone could add a tap, in the form.
						if (event.cancelable) event.preventDefault();
						mark(place);
					},
					{ capture: true, passive: false, signal: lift.signal }
				);
			}
		});
		map.on('click', ({ point }) => {
			const { x, y } = point;
			// A finger is wider than a symbol.
			const near = map.queryRenderedFeatures(
				[
					[x - 10, y - 10],
					[x + 10, y + 10]
				],
				{ layers: ['dots', 'stations'] }
			);
			// Among many dots, the one closest to the finger.
			const far = ({ geometry, properties }: (typeof near)[number]) => {
				const at = map.project((geometry as GeoJSON.Point).coordinates as [number, number]);
				const slot = slots.get(properties.name);
				const [dx, dy] = slot ? offset(slot) : [0, 0];
				return Math.hypot(at.x + dx - x, at.y + dy - y);
			};
			selected = near.sort((a, b) => far(a) - far(b))[0]?.properties.name ?? null;
		});
	}

	$effect(() => {
		map?.getSource<GeoJSONSource>('stations')?.setData(placed);
		map?.getSource<GeoJSONSource>('names')?.setData(placed);
	});
	$effect(() => {
		const feature = placed.features.filter((f) => f.properties!.name === selected);
		map
			?.getSource<GeoJSONSource>('selected')
			?.setData({ type: 'FeatureCollection', features: feature });
	});

	$effect(() => {
		map?.getSource<GeoJSONSource>('arcs')?.setData({
			type: 'FeatureCollection',
			features: [...slots.values()].map(({ centre, angle, radius }) => ({
				type: 'Feature',
				properties: { angle, radius },
				geometry: { type: 'Point', coordinates: centre }
			}))
		});
	});

	/** Where the phone is. It stays on this page: only the section My position sends it. */
	let here = $state.raw<GeolocationCoordinates>();
	$effect(() => {
		let watch: number | undefined;
		const stop = () => {
			if (watch !== undefined) navigator.geolocation.clearWatch(watch);
			watch = undefined;
		};
		// The page also lives with the screen off, where the GPS would only use the battery.
		const follow = () => {
			stop();
			if (document.hidden) return;
			watch = navigator.geolocation.watchPosition(
				({ coords }) => (here = coords),
				// Without the permission there is no dot. A lost signal leaves the last place.
				({ code, PERMISSION_DENIED }) => {
					if (code === PERMISSION_DENIED) here = undefined;
				},
				{ enableHighAccuracy: true, maximumAge: 10_000 }
			);
		};
		follow();
		document.addEventListener('visibilitychange', follow);
		return () => {
			document.removeEventListener('visibilitychange', follow);
			stop();
		};
	});
	$effect(() => {
		const source = map?.getSource<GeoJSONSource>('here');
		if (!source || !here) return void source?.setData({ type: 'FeatureCollection', features: [] });
		const { latitude, longitude, accuracy } = here;
		source.setData({
			type: 'FeatureCollection',
			features: [
				circle(latitude, longitude, accuracy / 1000),
				{
					type: 'Feature',
					properties: {},
					geometry: { type: 'Point', coordinates: [longitude, latitude] }
				}
			]
		});
	});

	/** Whether each station is a dot, as the map knows it. */
	const dots: Record<string, boolean> = {};
	$effect(() => {
		if (!map) return;
		features.features.forEach((f, i) => {
			const id: string = f.properties!.name;
			if ((dots[id] ?? false) === near[i]) return;
			dots[id] = near[i];
			for (const source of ['stations', 'names'])
				map!.setFeatureState({ source, id }, { dot: near[i] });
		});
	});

	$effect(() => {
		const source = map?.getSource<GeoJSONSource>('track');
		// Read here to draw the track again when the station moves.
		const position = station?.position;
		if (!source) return;
		let current = true;
		const draw = (coordinates: [number, number][]) =>
			source.setData({
				type: 'Feature',
				properties: {},
				geometry: { type: 'LineString', coordinates }
			});
		if (!selected || !position) draw([]);
		else {
			engine.track({ name: selected }).then(({ points }) => {
				const line = points.map(([, latitude, longitude]): [number, number] => [
					longitude,
					latitude
				]);
				if (current) draw([...line, [position.longitude, position.latitude]]);
			});
		}
		return () => (current = false);
	});
</script>

<h1 class="hidden">{t('map.title')}</h1>
<div class="map" {@attach open}></div>
<div class="top">
	<span class="count">{holding ? t('points.release') : t('map.count', { n: count })}</span>
	<button class="round" disabled={!map} aria-label={t('points.new')} onclick={() => mark()}>
		<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5v14M5 12h14" /></svg>
	</button>
	<a class="round" href={resolve('/settings')} aria-label={t('settings.title')}>
		<svg viewBox="0 0 24 24" aria-hidden="true">
			<path
				d="M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0 2 2 0 1 0-4 0M7 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0"
			/>
		</svg>
	</a>
</div>

{#if station}
	<section class="card">
		<Mark symbol={station.position?.symbol} />
		<div>
			<h2>{station.name}</h2>
			<p class="soft">
				{age(station.heard)}
				{#if station.position}· {fromCentre(station.position)?.text}{/if}
			</p>
			{#if station.position?.comment}<p class="line">{station.position.comment}</p>{/if}
		</div>
		<a class="button" href="{resolve('/station')}?name={encodeURIComponent(station.name)}">
			{t('map.details')}
		</a>
	</section>
{/if}

<style>
	.map {
		position: absolute;
		inset: 0;
	}
	.hidden {
		position: absolute;
		clip-path: inset(50%);
	}
	.top {
		position: absolute;
		inset: calc(12px + var(--top)) calc(12px + var(--right)) auto auto;
		display: flex;
		align-items: center;
		gap: 8px;
	}
	.round {
		background: var(--card);
	}
	.count {
		padding: 6px 12px;
		border: 1px solid var(--line);
		border-radius: 20px;
		background: var(--card);
		font-size: 14px;
	}
	.card {
		position: absolute;
		inset: auto 12px 36px;
		max-width: 520px;
		margin: 0;
		padding: 14px;
		display: grid;
		grid-template-columns: auto 1fr auto;
		align-items: center;
		gap: 14px;
	}
	h2 {
		margin: 0;
	}
	.line {
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}
	.map :global(.maplibregl-ctrl-attrib) {
		color: #1b1c1a;
	}
</style>
