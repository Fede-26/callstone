<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import { age, coordinates, distance } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import { t, type Key } from '#lib/i18n.ts';

	const c = $derived(app.connection);
	const s = $derived(app.settings);
	let busy = $state(false);

	async function run(action: Promise<void>) {
		busy = true;
		try {
			await action;
			await app.update();
		} finally {
			busy = false;
		}
	}
</script>

<Header title={t('connections.title')} />

<section class="card">
	<h2>APRS-IS</h2>
	<p aria-live="polite">
		{#if c.state === 'connected'}
			{t('connections.connected', { server: c.server, age: age(c.since) })}
		{:else if c.state === 'waiting'}
			{t(`connections.${c.reason}`)}
		{:else}
			{t(`connections.${c.state}`)}
		{/if}
	</p>
	<p class="soft">
		{#if s.filter}
			{t('connections.filter', { filter: s.filter })}
		{:else if s.latitude !== undefined && s.longitude !== undefined}
			{t('connections.area', {
				radius: distance(s.radius),
				place: coordinates(s.latitude, s.longitude)
			})}
		{/if}
	</p>
	<p class="soft">
		{#if c.state === 'connected' && c.verified}
			{t('connections.verified', { callsign: s.callsign })}
		{:else if c.state === 'connected' && s.callsign && app.passcode && s.transmit}
			{t('connections.notVerified', { callsign: s.callsign })}
		{:else if !s.callsign || !app.passcode || !s.transmit}
			{t('connections.receiveOnly')}
		{/if}
	</p>
	<div>
		{#if c.state === 'off'}
			<button class="primary" disabled={busy} onclick={() => run(engine.listen({ on: true }))}>
				{t('connections.start')}
			</button>
		{:else}
			<button disabled={busy} onclick={() => run(engine.listen({ on: false }))}>
				{t('connections.stop')}
			</button>
		{/if}
		{#if c.state === 'waiting'}
			<button disabled={busy} onclick={() => run(engine.reconnect())}>
				{t('connections.retry')}
			</button>
		{/if}
		<a class="button" href={resolve('/area')}>{t('connections.change')}</a>
	</div>
</section>

<section class="card">
	<h2>{t('beacon.title')}</h2>
	<p class="soft">
		{#if s.beacon.mode === 'off'}
			{t('beacon.state.off')}
		{:else}
			{t('beacon.state.on', {
				mode: t(`beacon.${s.beacon.mode}`),
				precision: t(`beacon.precision.${s.beacon.hidden[s.beacon.mode]}` as Key)
			})}
			{#if app.beaconSent}{t('beacon.sent', { age: age(app.beaconSent) })}{/if}
		{/if}
	</p>
	<div><a class="button" href={resolve('/beacon')}>{t('beacon.open')}</a></div>
</section>

<section class="card">
	<h2>{t('connections.tnc')}</h2>
	<p class="soft">{t('connections.tncHint')}</p>
</section>

<style>
	p {
		margin-bottom: 8px;
	}
	div {
		display: flex;
		flex-wrap: wrap;
		gap: 8px;
		margin-top: 16px;
	}
</style>
