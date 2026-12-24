<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import { age, coordinates, distance } from '#lib/format.ts';
	import Field from '#lib/Field.svelte';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import Level from '#lib/Level.svelte';
	import Passcode from '#lib/Passcode.svelte';
	import { t, type Key } from '#lib/i18n.ts';

	const c = $derived(app.internet);
	const r = $derived(app.tnc);
	const s = $derived(app.settings);
	let busy = $state(false);

	/** What does not fit in a frame of the radio: see Ax25.kt. */
	const unfit = $derived(!/^[A-Z0-9]+(-(\d|1[0-5]))?$/.test(s.callsign));

	const sending = $derived(r.state === 'connected' && r.verified);
	const coverage = $derived.by(() => {
		const { testing, gateway, heard = 0, silent = 0 } = app.coverage;
		if (testing) return t('coverage.testing');
		if (silent > heard) return t('coverage.silent', { age: age(silent) });
		if (gateway) return t('coverage.heard', { gateway, age: age(heard) });
		return t(sending ? 'coverage.never' : 'coverage.off');
	});

	const test = () => run(engine.test().then(() => {}));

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
				{#if app.coverage.testing}
					{t('coverage.testing')}
				{:else if c.state === 'connected'}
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
			disabled={busy || app.coverage.testing}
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
	{#if app.passcode}
		<label class="item">
			<Icon name="send" />
			<span>
				{t('connections.transmit')}
				<small>
					{#if !s.transmit}
						{t('connections.receiveOnly')}
					{:else if c.state === 'connected' && !c.verified}
						{t('connections.notVerified', { callsign: s.callsign })}
					{:else}
						{t('connections.transmits', { callsign: s.callsign })}
					{/if}
				</small>
			</span>
			<input
				type="checkbox"
				role="switch"
				checked={s.transmit}
				onchange={(e) => app.set({ transmit: e.currentTarget.checked })}
			/>
		</label>
	{:else}
		<Passcode />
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
	<Field name="tncLink" />
	{#if s.tncLink === 'audio'}
		<Field name="tncPtt" />
		{#if s.tncPtt === 'vox'}<p class="soft">{t('connections.vox')}</p>{/if}
	{/if}
	{#if s.tncLink === 'ble'}<p class="soft">{t('connections.ble')}</p>{/if}
	{#if s.tncLink === 'mic'}<p class="soft">{t('connections.mic')}</p>{/if}
	{#if app.hasTnc}
		<label class="item">
			<Icon name="antenna" />
			<span>
				{t('connections.listen')}
				<small aria-live="polite">
					{#if r.state === 'connected'}
						{t('connections.connected', { server: r.server, age: age(r.since) })}
					{:else if r.state === 'waiting'}
						{t(
							r.reason === 'lost'
								? 'connections.lost'
								: s.tncLink === 'tcp'
									? 'connections.tnc.unreachable'
									: `connections.${s.tncLink}.unreachable`
						)}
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
		{#if (s.tncLink === 'audio' || s.tncLink === 'mic') && r.state === 'connected'}<Level />{/if}
		{#if r.state === 'waiting'}
			<button class="item" disabled={busy} onclick={() => run(engine.reconnect({ line: 'tnc' }))}>
				<Icon name="refresh" />
				{t('connections.retry')}
			</button>
		{/if}
		{#if s.tncLink !== 'mic'}
			<label class="item">
				<Icon name="send" />
				<span>
					{t('connections.transmit')}
					<small>
						{#if !s.tncTransmit}
							{t('connections.receiveOnly')}
						{:else if unfit}
							{t('connections.tnc.unfit')}
						{:else}
							{t('connections.transmits', { callsign: s.callsign })}
						{/if}
					</small>
				</span>
				<input
					type="checkbox"
					role="switch"
					checked={s.tncTransmit}
					onchange={(e) => app.set({ tncTransmit: e.currentTarget.checked })}
				/>
			</label>
			{#if s.tncTransmit}
				<Field name="tncDigipeat" />
				<Field name="tncTest" />
				{#if s.tncTest || app.coverage.heard}
					<div class="item">
						<Icon name="flag" />
						<span>
							{t('coverage.title')}
							<small aria-live="polite">{coverage}</small>
						</span>
						{#if s.tncTest}
							<button disabled={busy || app.coverage.testing || !sending} onclick={test}>
								{t('coverage.start')}
							</button>
						{/if}
					</div>
				{/if}
			{/if}
		{/if}
		<Field name="tncGateway" />
		{#if s.tncGateway && (c.state !== 'connected' || !c.verified)}
			<p class="soft">{t('connections.gateway.waiting')}</p>
		{/if}
	{:else}
		<Field name="tncHost" />
		<p class="soft">{t('connections.tnc.hint')}</p>
	{/if}
</section>

<section class="part">
	<h2>{t('packets.title')}</h2>
	<a class="item" href={resolve('/packets')}>
		<Icon name="list" />
		<span>{t('packets.open')}<small>{t('packets.text')}</small></span>
		<Icon name="chevron-right" />
	</a>
</section>
