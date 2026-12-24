<script lang="ts">
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { app } from '#lib/app.svelte.ts';
	import Empty from '#lib/Empty.svelte';
	import { age, altitude, compass, coordinates, fromCentre, speed } from '#lib/format.ts';
	import { channel } from '#lib/frequency.ts';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import { has, t } from '#lib/i18n.ts';
	import Mark from '#lib/Mark.svelte';
	import MiniMap from '#lib/MiniMap.svelte';
	import PointRow from '#lib/PointRow.svelte';
	import { describe } from '#lib/symbols.ts';

	const name = $derived(page.url.searchParams.get('name') ?? '');
	const station = $derived(app.stations.get(name));
	const mine = $derived(app.points.get(name));
	const position = $derived(station?.position);
	const symbol = $derived(position && describe(position.symbol));
	const hint = $derived(symbol && `${symbol.key}.hint`);

	const facts = $derived.by(() => {
		if (!station) return [];
		const p = station.position;
		const c = channel(station);
		const status = p?.status && `mice.${p.status.toLowerCase()}`;
		const rows: [string, string | 0 | undefined][] = [
			[t('station.frequency'), c && `${c.mhz} MHz`],
			[t('station.tone'), c?.tone],
			[t('station.shift'), c?.shift],
			[t('station.heard'), age(station.heard)],
			[t('station.onAir'), station.onAir && age(station.onAir)],
			[t('station.located'), station.located ? age(station.located) : t('station.never')],
			[t('station.distance'), p && fromCentre(p)?.text],
			[t('station.position'), p && coordinates(p.latitude, p.longitude)],
			[t('station.precision'), p?.ambiguity ? t('station.approximate') : undefined],
			[t('station.speed'), p?.speedKmh ? speed(p.speedKmh) : undefined],
			[
				t('station.course'),
				p?.speedKmh && p.course ? `${p.course}° ${compass(p.course)}` : undefined
			],
			[t('station.altitude'), p?.altitudeM === undefined ? undefined : altitude(p.altitudeM)],
			[t('station.comment'), p?.comment],
			[t('station.status'), station.status],
			[t('station.mice'), status && has(status) ? t(status) : undefined],
			[t('station.sender'), station.sender],
			[t('station.packets'), String(station.packets)]
		];
		return rows.filter(([, value]) => value);
	});
</script>

<Header title={name} back />

{#if station}
	<section class="kind">
		<Mark symbol={position?.symbol} />
		<div>
			<b>{symbol?.name ?? t('station.unknown')}</b>
			{#if position}<code>{position.symbol}</code>{/if}
			{#if hint && has(hint)}<p class="soft">{t(hint)}</p>{/if}
		</div>
	</section>
	{#if !station.sender}
		<a class="item" href="{resolve('/conversation')}?with={encodeURIComponent(name)}">
			<Icon name="message" />
			{t('station.write')}
		</a>
	{/if}
	{#if mine}
		<PointRow point={mine} />
	{:else if station.sender && station.live}
		<a class="item" href="{resolve('/point')}?name={encodeURIComponent(name)}">
			<Icon name="flag" />
			<span>
				{t('points.take')}<small>{t('points.take.hint', { callsign: station.sender })}</small>
			</span>
			<Icon name="chevron-right" />
		</a>
	{/if}
	{#if position}
		<MiniMap {position} />
		<a class="item" href="{resolve('/')}?station={encodeURIComponent(name)}">
			<Icon name="map" />
			{t('station.map')}
		</a>
	{/if}
	<dl class="part">
		{#each facts as [label, value] (label)}
			<div>
				<dt>{label}</dt>
				<dd>{value}</dd>
			</div>
		{/each}
	</dl>
	<section class="part">
		<h2>{t('station.raw')}</h2>
		<p class="data">{station.raw}</p>
	</section>
{:else}
	<Empty title={t('station.missing')} hint={t('station.missingHint')} />
{/if}

<style>
	.kind {
		display: flex;
		align-items: center;
		gap: 14px;
		margin-bottom: 16px;
	}
	code {
		color: var(--soft);
	}
	dl {
		margin: 12px 0 0;
	}
	dl div {
		display: grid;
		grid-template-columns: minmax(110px, 1fr) 2fr;
		gap: 12px;
		padding: 7px 0;
	}
	dt {
		color: var(--soft);
	}
	dd {
		margin: 0;
		overflow-wrap: anywhere;
	}
</style>
