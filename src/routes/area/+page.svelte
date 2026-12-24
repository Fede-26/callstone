<script lang="ts">
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { untrack } from 'svelte';
	import type { GeoJSONSource, Map } from 'maplibre-gl';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import { distance } from '#lib/format.ts';
	import { t } from '#lib/i18n.ts';
	import { areaView, circle, createMap } from '#lib/map.ts';
	import Select from '#lib/Select.svelte';
	import { catalogue } from '#lib/settings.ts';

	const first = app.settings.latitude === undefined;
	let radius = $state(app.settings.radius);
	let map = $state.raw<Map>();
	let centre = $state.raw(areaView().center);
	let locating = $state(false);
	let problem = $state(false);

	function open(container: HTMLElement) {
		let closed = false;
		createMap(container, untrack(areaView)).then((ready) => {
			if (!ready || closed) return ready?.remove();
			ready.addSource('area', {
				type: 'geojson',
				data: circle(centre[1], centre[0], radius)
			});
			ready.addLayer({
				id: 'area',
				type: 'fill',
				source: 'area',
				paint: { 'fill-color': '#1d7f9c', 'fill-opacity': 0.18, 'fill-outline-color': '#1d7f9c' }
			});
			ready.on('move', () => {
				const { lng, lat } = ready.getCenter().wrap();
				centre = [lng, lat];
			});
			map = ready;
		});
		return () => {
			closed = true;
			map?.remove();
		};
	}

	$effect(() => {
		const data = circle(centre[1], centre[0], radius);
		map?.getSource<GeoJSONSource>('area')?.setData(data);
	});

	function locate() {
		locating = true;
		problem = false;
		navigator.geolocation.getCurrentPosition(
			({ coords }) => {
				locating = false;
				map?.flyTo({ center: [coords.longitude, coords.latitude], zoom: 8 });
			},
			() => {
				locating = false;
				problem = true;
			},
			// The area is tens of kilometres wide: a quick position is better than an exact one.
			{ timeout: 20_000, maximumAge: 600_000 }
		);
	}

	async function save(listen = false) {
		await app.set({
			longitude: Number(centre[0].toFixed(3)),
			latitude: Number(centre[1].toFixed(3)),
			radius
		});
		if (listen) await engine.listen({ line: 'internet', on: true });
		if (first) goto(resolve('/'), { replaceState: true });
		else history.back();
	}
</script>

<div class="page">
	<div class="map" {@attach open}></div>
	<div class="cross" aria-hidden="true"></div>
	<section class="card">
		<h2>{t('area.title')}</h2>
		<p class="soft">{t(app.settings.filter ? 'area.filter' : 'area.hint')}</p>
		<div class="row">
			<label for="radius">
				{t('settings.radius')}
				<Select
					id="radius"
					title={t('settings.radius')}
					value={radius}
					options={catalogue.radius.options.map((o) => ({ value: o, label: distance(o) }))}
					onselect={(o) => (radius = o)}
				/>
			</label>
			<button onclick={locate} disabled={!map || locating}>
				{locating ? t('area.locating') : t('area.locate')}
			</button>
		</div>
		{#if problem}<p class="bad" role="alert">{t('area.problem')}</p>{/if}
		<button class="primary" onclick={() => save(first)} disabled={!map}>
			{first ? t('area.start') : t('area.save')}
		</button>
		{#if first}
			<button class="later" onclick={() => save()} disabled={!map}>{t('area.later')}</button>
		{/if}
	</section>
</div>

<style>
	.page {
		position: absolute;
		inset: 0;
		display: grid;
		grid-template-rows: minmax(0, 1fr) auto;
	}
	.map,
	.cross {
		grid-area: 1 / 1;
	}
	.cross {
		position: relative;
		z-index: 1;
		place-self: center;
		width: 28px;
		height: 28px;
		pointer-events: none;
		background:
			linear-gradient(#b23b32, #b23b32) center / 2px 100% no-repeat,
			linear-gradient(#b23b32, #b23b32) center / 100% 2px no-repeat;
	}
	.card {
		margin: 0;
		border-radius: 0;
		border-width: 1px 0 0;
		padding: 16px calc(16px + var(--right)) calc(16px + var(--bottom)) calc(16px + var(--left));
	}
	.row {
		display: flex;
		flex-wrap: wrap;
		align-items: end;
		gap: 8px 24px;
		margin: 12px 0;
	}
	label {
		display: grid;
		font-size: 14px;
	}
	.primary,
	.later {
		width: 100%;
	}
	.later {
		margin-top: 8px;
	}
	.bad {
		margin-bottom: 12px;
	}
	/* On its side a phone has no height to spare. */
	@media (min-width: 720px) {
		.page {
			grid-template: minmax(0, 1fr) / minmax(0, 1fr) 320px;
		}
		.card {
			border-width: 0 0 0 1px;
			overflow-y: auto;
			padding-top: calc(16px + var(--top));
		}
	}
</style>
