<script lang="ts">
	import { resolve } from '$app/paths';
	import { untrack } from 'svelte';
	import type { GeoJSONSource, Map } from 'maplibre-gl';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import Field from '#lib/Field.svelte';
	import { age } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import { t, type Key } from '#lib/i18n.ts';
	import { areaView, cell, createMap, type View } from '#lib/map.ts';
	import Select from '#lib/Select.svelte';
	import { modes, type Mode } from '#lib/settings.ts';

	const saved = $derived(app.settings.beacon);
	const missing = $derived(
		!app.passcode ? 'passcode' : !app.settings.transmit ? 'transmit' : undefined
	);
	const precisions = [0, 1, 2, 3].map((value) => ({
		value,
		label: t(`beacon.precision.${value}` as Key)
	}));

	let mode = $state<Mode | undefined>(
		untrack(() => (saved.mode === 'off' ? undefined : saved.mode))
	);
	const hidden = $derived(mode && saved.hidden[mode]);
	let denied = $state(false);
	let unrestricted = $state<boolean>();
	engine.battery({ ask: false }).then((b) => (unrestricted = b.unrestricted));

	/** The place of a fixed station, as [longitude, latitude]: the centre of the map. */
	const start: View = untrack(() =>
		saved.latitude === undefined
			? { center: areaView().center, zoom: 11 }
			: { center: [saved.longitude!, saved.latitude], zoom: 11 }
	);
	let centre = $state.raw(start.center);
	let map = $state.raw<Map>();

	function open(container: HTMLElement) {
		let closed = false;
		createMap(container, start).then((ready) => {
			if (!ready || closed) return ready?.remove();
			ready.addSource('cell', { type: 'geojson', data: cell(centre[1], centre[0], hidden ?? 0) });
			ready.addLayer({
				id: 'cell',
				type: 'fill',
				source: 'cell',
				paint: { 'fill-color': '#1d7f9c', 'fill-opacity': 0.3, 'fill-outline-color': '#1d7f9c' }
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
			map = undefined;
		};
	}
	$effect(() => {
		const data = cell(centre[1], centre[0], hidden ?? 0);
		map?.getSource<GeoJSONSource>('cell')?.setData(data);
	});

	const precise = (key: Mode | 'once', value: number) =>
		app.set({ beacon: { ...saved, hidden: { ...saved.hidden, [key]: value } } });

	async function activate() {
		if (!mode || hidden === undefined) return;
		denied = mode !== 'fixed' && !(await engine.allowLocation()).allowed;
		if (denied) return;
		const place =
			mode === 'fixed'
				? { latitude: Number(centre[1].toFixed(5)), longitude: Number(centre[0].toFixed(5)) }
				: {};
		await app.set({ beacon: { ...saved, ...place, mode } });
		if (app.connection.state === 'off') await engine.listen({ on: true });
		if (!unrestricted) await allow();
		await app.update();
	}

	async function allow() {
		unrestricted = (await engine.battery({ ask: true })).unrestricted;
	}

	let result = $state<'busy' | 'done' | 'offline' | 'lost'>();
	function once() {
		const { once: digits } = saved.hidden;
		if (digits === undefined) return;
		result = 'busy';
		navigator.geolocation.getCurrentPosition(
			async ({ coords: { latitude, longitude } }) => {
				const { sent } = await engine.locate({ latitude, longitude, hidden: digits });
				result = sent ? 'done' : 'offline';
				await app.update();
			},
			() => (result = 'lost'),
			{ enableHighAccuracy: true, timeout: 30_000, maximumAge: 10_000 }
		);
	}
</script>

{#snippet precision(key: Mode | 'once')}
	<label for="precision-{key}">
		{t('beacon.precision')}
		<Select
			id="precision-{key}"
			title={t('beacon.precision')}
			value={saved.hidden[key] ?? -1}
			options={saved.hidden[key] === undefined
				? [{ value: -1, label: t('beacon.choose') }, ...precisions]
				: precisions}
			onselect={(value) => value >= 0 && precise(key, value)}
		/>
	</label>
{/snippet}

<Header title={t('beacon.title')} back />
<p class="soft intro">{t('beacon.public')}</p>

{#if missing}
	<section class="card">
		<p>{t(`beacon.missing.${missing}`)}</p>
		<a class="button" href={resolve('/settings')}>{t('settings.title')}</a>
	</section>
{:else}
	<section class="card">
		<h2>{t('beacon.automatic')}</h2>
		<div class="state" aria-live="polite">
			{#if saved.mode === 'off'}
				<p>{t('beacon.state.off')}</p>
			{:else}
				<p>
					{t('beacon.state.on', {
						mode: t(`beacon.${saved.mode}`),
						precision: t(`beacon.precision.${saved.hidden[saved.mode]}` as Key)
					})}
				</p>
				<p class="soft">
					{#if app.connection.state !== 'connected'}
						{t('beacon.state.offline')}
					{:else if !app.connection.verified}
						{t('connections.notVerified', { callsign: app.settings.callsign })}
					{:else if app.beaconSent}
						{t('beacon.sent', { age: age(app.beaconSent) })}
					{:else}
						{t(saved.mode === 'fixed' ? 'beacon.waiting.fixed' : 'beacon.waiting')}
					{/if}
				</p>
				<button onclick={() => app.set({ beacon: { ...saved, mode: 'off' } })}>
					{t('beacon.stop')}
				</button>
			{/if}
		</div>
		<fieldset>
			<legend>{t('beacon.mode')}</legend>
			{#each modes as option (option)}
				<label class="mode">
					<input type="radio" name="mode" value={option} bind:group={mode} />
					<span>
						{t(`beacon.${option}`)}
						<small class="soft">{t(`beacon.${option}.hint`)}</small>
					</span>
				</label>
			{/each}
		</fieldset>
		{#if mode}
			{@render precision(mode)}
			{#if mode === 'fixed'}
				<p class="soft">{t(hidden ? 'beacon.place' : 'beacon.place.exact')}</p>
				<div class="frame">
					<div class="map" {@attach open}></div>
					<div class="cross" aria-hidden="true"></div>
				</div>
			{/if}
			{#if denied}<p class="bad" role="alert">{t('beacon.denied')}</p>{/if}
			{#if mode !== saved.mode || mode === 'fixed'}
				<button
					class="primary"
					disabled={hidden === undefined || (mode === 'fixed' && !map)}
					onclick={activate}
				>
					{t(mode === saved.mode ? 'beacon.save' : 'beacon.start')}
				</button>
			{/if}
		{/if}
	</section>

	{#if saved.mode !== 'off' && unrestricted !== undefined}
		<section class="card">
			<h2>{t('beacon.battery.title')}</h2>
			<p class="soft">{t(unrestricted ? 'beacon.battery.ok' : 'beacon.battery.ask')}</p>
			{#if !unrestricted}<button onclick={allow}>{t('beacon.battery.allow')}</button>{/if}
		</section>
	{/if}

	<section class="card">
		<h2>{t('beacon.once')}</h2>
		<p class="soft">{t('beacon.once.hint')}</p>
		{@render precision('once')}
		<button onclick={once} disabled={saved.hidden.once === undefined || result === 'busy'}>
			{t('beacon.once')}
		</button>
		{#if result}
			<p class={{ bad: result === 'offline' || result === 'lost' }} role="status">
				{t(`beacon.once.${result}`)}
			</p>
		{/if}
	</section>

	<section class="card">
		<h2>{t('beacon.look')}</h2>
		<Field name="beaconSymbol" />
		<Field name="beaconComment" />
	</section>
{/if}

<style>
	.intro {
		margin-bottom: 16px;
	}
	.card {
		display: grid;
		justify-items: start;
		gap: 12px;
	}
	.card > :global(*) {
		min-width: 0;
	}
	h2 {
		margin: 0;
	}
	.state {
		display: grid;
		justify-items: start;
		gap: 8px;
	}
	fieldset {
		margin: 0;
		padding: 0;
		border: 0;
		justify-self: stretch;
	}
	legend {
		padding: 0;
		font-weight: 600;
	}
	.mode {
		display: flex;
		align-items: center;
		gap: 12px;
		min-height: 48px;
		padding: 8px 0;
	}
	.mode input {
		flex: none;
		width: 22px;
		min-height: 22px;
		margin: 0;
		accent-color: var(--teal);
	}
	small {
		display: block;
		font-size: 14px;
		line-height: 1.35;
	}
	label:not(.mode) {
		display: grid;
		gap: 4px;
	}
	.frame {
		position: relative;
		justify-self: stretch;
		height: 260px;
		overflow: hidden;
		border: 1px solid var(--line);
		border-radius: 14px;
	}
	.map {
		position: absolute;
		inset: 0;
	}
	.cross {
		position: absolute;
		inset: 0;
		margin: auto;
		width: 14px;
		height: 14px;
		border: 3px solid #fff;
		border-radius: 50%;
		background: #c2542d;
		pointer-events: none;
	}
</style>
