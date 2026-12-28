<script lang="ts">
	import { resolve } from '$app/paths';
	import { untrack } from 'svelte';
	import type { GeoJSONSource, Map } from 'maplibre-gl';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import Field from '#lib/Field.svelte';
	import { age } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import { t, type Key } from '#lib/i18n.ts';
	import { areaView, cell, createMap, type View } from '#lib/map.ts';
	import Mark from '#lib/Mark.svelte';
	import Select from '#lib/Select.svelte';
	import { modes, type Mode } from '#lib/settings.ts';
	import { describe } from '#lib/symbols.ts';

	const saved = $derived(app.settings.beacon);
	const missing = $derived(app.missing);
	const precisions = [0, 1, 2, 3].map((value) => ({
		value,
		label: t(`beacon.precision.${value}` as Key)
	}));

	let mode = $state<Mode | undefined>(
		untrack(() => (saved.mode === 'off' ? saved.last : saved.mode))
	);
	const hidden = $derived(mode && saved.hidden[mode]);
	let denied = $state(false);
	let unrestricted = $state<boolean>();
	engine.battery({ ask: false }).then((b) => (unrestricted = b.unrestricted));

	/** The place of a fixed station, as [longitude, latitude]: the centre of the map. */
	const start: View = untrack(() =>
		saved.latitude === undefined
			? { center: areaView().center, zoom: 11 }
			: // Close enough to recognise the place, with the whole area in view if it hides some digits.
				{
					center: [saved.longitude!, saved.latitude],
					zoom: [15, 14, 11, 8][saved.hidden.fixed ?? 0]
				}
	);
	let centre = $state.raw(start.center);
	let map = $state.raw<Map>();
	/** Whether everything that a position needs is there. */
	const ready = $derived(hidden !== undefined && (mode !== 'fixed' || map !== undefined));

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
			// The place in use changes only with its own button: each stop of the map would leave as a position.
			ready.on('moveend', () => {
				if (saved.mode !== 'fixed') app.set({ beacon: { ...saved, ...chosen() } });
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

	const precise = (key: Mode, value: number) =>
		app.set({ beacon: { ...saved, hidden: { ...saved.hidden, [key]: value } } });
	/** The centre of the map, about one metre exact. */
	const chosen = () => ({
		latitude: Number(centre[1].toFixed(5)),
		longitude: Number(centre[0].toFixed(5))
	});

	async function activate() {
		if (!mode || hidden === undefined) return;
		denied = mode !== 'fixed' && !(await engine.allowLocation()).allowed;
		if (denied) return;
		const place = mode === 'fixed' ? chosen() : {};
		await app.set({ beacon: { ...saved, ...place, mode, last: mode } });
		if (app.internet.state === 'off' && app.tnc.state === 'off') {
			// The one that can send, if only one can.
			const internet = app.passcode && app.settings.transmit;
			await engine.listen({ line: internet ? 'internet' : 'tnc', on: true });
		}
		if (!unrestricted) await allow();
		await app.update();
	}

	async function allow() {
		unrestricted = (await engine.battery({ ask: true })).unrestricted;
	}

	let result = $state<'busy' | 'done' | 'offline' | 'lost'>();
	/** Sends the position of the chosen mode once, and leaves the automatic sending as it is. */
	async function once() {
		if (!mode || hidden === undefined) return;
		const plan = { mode, hidden };
		async function send(place: { latitude: number; longitude: number }) {
			const { sent } = await engine.locate({ ...place, ...plan });
			result = sent ? 'done' : 'offline';
			await app.update();
		}
		result = 'busy';
		if (mode === 'fixed') {
			const place = chosen();
			const moved = place.latitude !== saved.latitude || place.longitude !== saved.longitude;
			await app.set({ beacon: { ...saved, ...place } });
			// Automatic sending starts again from a new place, and at once.
			if (saved.mode === 'fixed' && moved) {
				result = app.sends ? 'done' : 'offline';
				return;
			}
			return send(place);
		}
		navigator.geolocation.getCurrentPosition(
			({ coords: { latitude, longitude } }) => send({ latitude, longitude }),
			() => (result = 'lost'),
			{ enableHighAccuracy: true, timeout: 30_000, maximumAge: 10_000 }
		);
	}
</script>

{#snippet precision(key: Mode)}
	<div class="item">
		<Icon name="target" />
		<label for="precision-{key}">{t('beacon.precision')}</label>
		<Select
			id="precision-{key}"
			title={t('beacon.precision')}
			value={saved.hidden[key] ?? -1}
			options={saved.hidden[key] === undefined
				? [{ value: -1, label: t('beacon.choose') }, ...precisions]
				: precisions}
			onselect={(value) => value >= 0 && precise(key, value)}
		/>
	</div>
{/snippet}

<Header title={t('beacon.title')} back />
<p class="soft intro">{t('beacon.public')}</p>

{#if missing}
	<section class="part">
		<p>{t(`beacon.missing.${missing}`)}</p>
		<a class="button" href={resolve('/settings')}>{t('settings.title')}</a>
	</section>
{:else}
	<section class="part">
		<h2>{t('beacon.send')}</h2>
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
					{#if !app.sends}
						{app.internet.state === 'connected' && app.passcode && app.settings.transmit
							? t('connections.notVerified', { callsign: app.settings.callsign })
							: t('beacon.state.offline')}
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
				<label class="item">
					<Icon name={option === 'fixed' ? 'map-pin' : option} />
					<span>
						{t(`beacon.${option}`)}
						<small>{t(`beacon.${option}.hint`)}</small>
					</span>
					<input
						type="radio"
						name="mode"
						value={option}
						bind:group={mode}
						onchange={() => app.set({ beacon: { ...saved, last: option } })}
					/>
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
			<div class="actions">
				<button class="primary" disabled={!ready || result === 'busy'} onclick={once}>
					{t('beacon.once')}
				</button>
				{#if mode !== saved.mode || mode === 'fixed'}
					<button disabled={!ready} onclick={activate}>
						{t(mode === saved.mode ? 'beacon.save' : 'beacon.start')}
					</button>
				{/if}
			</div>
			{#if result}
				<p class={{ bad: result === 'offline' || result === 'lost' }} role="status">
					{t(`beacon.once.${result}`)}
				</p>
			{/if}
		{/if}
	</section>

	{#if saved.mode !== 'off' && unrestricted !== undefined}
		<section class="part">
			<h2>{t('beacon.battery.title')}</h2>
			<p class="soft">{t(unrestricted ? 'beacon.battery.ok' : 'beacon.battery.ask')}</p>
			{#if !unrestricted}<button onclick={allow}>{t('beacon.battery.allow')}</button>{/if}
		</section>
	{/if}

	<section class="part">
		<h2>{t('beacon.look')}</h2>
		<a class="item" href={resolve('/symbol')}>
			{#if app.settings.beaconSymbol === 'auto'}
				<Icon name="mood-smile" />
			{:else}
				<Mark symbol={app.settings.beaconSymbol} />
			{/if}
			<span>
				{t('settings.beaconSymbol')}
				<small>
					{app.settings.beaconSymbol === 'auto'
						? t('settings.beaconSymbol.hint')
						: describe(app.settings.beaconSymbol).name}
				</small>
			</span>
			<Icon name="chevron-right" />
		</a>
		<Field name="beaconComment" />
		<Field name="beaconMicE" />
		{#if app.settings.beaconMicE}<Field name="beaconStatus" />{/if}
	</section>
{/if}

<style>
	.intro {
		margin-bottom: 16px;
	}
	.part > p,
	.state {
		margin-bottom: 8px;
	}
	.actions {
		display: flex;
		flex-wrap: wrap;
		gap: 8px 16px;
		margin: 12px 0 8px;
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
	}
	legend {
		padding: 0;
		color: var(--soft);
		font-size: 14px;
	}
	[type='radio'] {
		width: 22px;
		min-height: 22px;
		margin: 0;
		accent-color: var(--accent);
	}
	.frame {
		position: relative;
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
