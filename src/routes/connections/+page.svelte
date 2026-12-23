<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import { age, coordinates, distance } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import { t, type Key } from '#lib/i18n.ts';

	const c = $derived(app.internet);
	const r = $derived(app.tnc);
	const s = $derived(app.settings);
	let busy = $state(false);

	/** What does not fit in a frame of the radio: see Ax25.kt. */
	const unfit = $derived(!/^[A-Z0-9]+(-(\d|1[0-5]))?$/.test(s.callsign));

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

<section class="part">
	<h2>APRS-IS</h2>
	<label class="item">
		<Icon name="world" />
		<span>
			{t('connections.listen')}
			<small aria-live="polite">
				{#if c.state === 'connected'}
					{t('connections.connected', { server: c.server, age: age(c.since) })}
				{:else if c.state === 'waiting'}
					{t(`connections.${c.reason}`)}
				{:else}
					{t(`connections.${c.state}`)}
				{/if}
			</small>
		</span>
		<input
			type="checkbox"
			role="switch"
			checked={c.state !== 'off'}
			disabled={busy}
			onchange={(e) => run(engine.listen({ line: 'internet', on: e.currentTarget.checked }))}
		/>
	</label>
	{#if c.state === 'waiting'}
		<button
			class="item"
			disabled={busy}
			onclick={() => run(engine.reconnect({ line: 'internet' }))}
		>
			<Icon name="refresh" />
			{t('connections.retry')}
		</button>
	{/if}
	<a class="item" href={resolve('/area')}>
		<Icon name="radar" />
		<span>
			{t('connections.change')}
			<small>
				{#if s.filter}
					{t('connections.filter', { filter: s.filter })}
				{:else if s.latitude !== undefined && s.longitude !== undefined}
					{t('connections.area', {
						radius: distance(s.radius),
						place: coordinates(s.latitude, s.longitude)
					})}
				{/if}
			</small>
		</span>
		<Icon name="chevron-right" />
	</a>
	{#if c.state === 'connected' || !s.callsign || !app.passcode || !s.transmit}
		<a class="item" href={resolve('/settings')}>
			<Icon name="send" />
			<span>
				{t('settings.transmit')}
				<small>
					{#if c.state === 'connected' && c.verified}
						{t('connections.verified', { callsign: s.callsign })}
					{:else if s.callsign && app.passcode && s.transmit}
						{t('connections.notVerified', { callsign: s.callsign })}
					{:else}
						{t('connections.receiveOnly')}
					{/if}
				</small>
			</span>
			<Icon name="chevron-right" />
		</a>
	{/if}
</section>

<section class="part">
	<h2>{t('beacon.title')}</h2>
	<a class="item" href={resolve('/beacon')}>
		<Icon name={s.beacon.mode === 'walk' || s.beacon.mode === 'car' ? s.beacon.mode : 'map-pin'} />
		<span>
			{t('beacon.open')}
			<small>
				{#if s.beacon.mode === 'off'}
					{t('beacon.state.off')}
				{:else}
					{t('beacon.state.on', {
						mode: t(`beacon.${s.beacon.mode}`),
						precision: t(`beacon.precision.${s.beacon.hidden[s.beacon.mode]}` as Key)
					})}
					{#if app.beaconSent}{t('beacon.sent', { age: age(app.beaconSent) })}{/if}
				{/if}
			</small>
		</span>
		<Icon name="chevron-right" />
	</a>
</section>

<section class="part">
	<h2>{t('connections.tnc')}</h2>
	{#if s.tncHost}
		<label class="item">
			<Icon name="antenna" />
			<span>
				{t('connections.listen')}
				<small aria-live="polite">
					{#if r.state === 'connected'}
						{t('connections.connected', { server: r.server, age: age(r.since) })}
					{:else if r.state === 'waiting'}
						{t(r.reason === 'lost' ? 'connections.lost' : 'connections.tnc.unreachable')}
					{:else}
						{t(`connections.${r.state}`)}
					{/if}
				</small>
			</span>
			<input
				type="checkbox"
				role="switch"
				checked={r.state !== 'off'}
				disabled={busy}
				onchange={(e) => run(engine.listen({ line: 'tnc', on: e.currentTarget.checked }))}
			/>
		</label>
		{#if r.state === 'waiting'}
			<button class="item" disabled={busy} onclick={() => run(engine.reconnect({ line: 'tnc' }))}>
				<Icon name="refresh" />
				{t('connections.retry')}
			</button>
		{/if}
	{/if}
	<a class="item" href={resolve('/settings')}>
		<Icon name={s.tncHost ? 'send' : 'antenna'} />
		<span>
			{t(s.tncHost ? 'settings.tncTransmit' : 'connections.tnc.add')}
			<small>
				{#if !s.tncHost}
					{t('connections.tnc.hint')}
				{:else if !s.tncTransmit}
					{t('connections.receiveOnly')}
				{:else if unfit}
					{t('connections.tnc.unfit')}
				{:else}
					{t('connections.tnc.transmits', { callsign: s.callsign })}
				{/if}
			</small>
		</span>
		<Icon name="chevron-right" />
	</a>
</section>
