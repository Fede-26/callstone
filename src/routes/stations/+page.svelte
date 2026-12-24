<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import Empty from '#lib/Empty.svelte';
	import { age, fromCentre } from '#lib/format.ts';
	import { channel } from '#lib/frequency.ts';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import { t } from '#lib/i18n.ts';
	import Mark from '#lib/Mark.svelte';
	import Select from '#lib/Select.svelte';
	import { describe } from '#lib/symbols.ts';

	const orders = ['recent', 'near', 'name'] as const;
	let query = $state('');
	let order = $state<(typeof orders)[number]>('recent');
	let shown = $state(100);

	const found = $derived.by(() => {
		const words = query.trim().toLowerCase();
		const rows = [...app.stations.values()]
			.filter((s) => s.live && (!s.sender || app.settings.objects || app.points.has(s.name)))
			.map((station) => ({
				station,
				channel: channel(station),
				from: station.position && fromCentre(station.position),
				kind: station.position ? describe(station.position.symbol).name : ''
			}))
			.filter(
				({ station: s, kind }) =>
					!words ||
					[s.name, kind, s.position?.comment, s.status].some((text) =>
						text?.toLowerCase().includes(words)
					)
			);
		return rows.sort((a, b) =>
			order === 'recent'
				? b.station.heard - a.station.heard
				: order === 'name'
					? a.station.name.localeCompare(b.station.name)
					: (a.from?.km ?? Infinity) - (b.from?.km ?? Infinity)
		);
	});
</script>

<Header title={t('stations.title')} />

{#if app.points.size}
	<a class="item" href={resolve('/points')}>
		<Icon name="flag" />
		<span>{t('points.title')}<small>{[...app.points.keys()].join(', ')}</small></span>
		<Icon name="chevron-right" />
	</a>
{/if}

{#if app.stations.size === 0}
	<Empty
		title={t('stations.empty')}
		hint={t(
			app.internet.state === 'off' && app.tnc.state === 'off' ? 'stations.off' : 'stations.wait'
		)}
	/>
{:else}
	<div class="tools">
		<input
			type="search"
			bind:value={query}
			placeholder={t('stations.search')}
			aria-label={t('stations.search')}
		/>
		<Select
			title={t('stations.order')}
			value={order}
			options={orders.map((o) => ({ value: o, label: t(`stations.order.${o}`) }))}
			onselect={(o) => (order = o)}
		/>
	</div>
	<ul>
		{#each found.slice(0, shown) as { station: s, channel: c, from, kind } (s.name)}
			<li>
				<a href="{resolve('/station')}?name={encodeURIComponent(s.name)}">
					<Mark symbol={s.position?.symbol} />
					<span>
						<b>{s.name}</b>
						{#if c}<span class="channel">{c.mhz} MHz</span>{/if}
						<small>{c ? c.rest || kind : s.position?.comment || s.status || kind}</small>
					</span>
					<span class="when">{age(s.heard)}<small>{from?.text ?? ''}</small></span>
				</a>
			</li>
		{:else}
			<li class="soft none">{t('stations.none')}</li>
		{/each}
	</ul>
	{#if found.length > shown}
		<button onclick={() => (shown += 200)}>
			{t('stations.more', { n: found.length - shown })}
		</button>
	{/if}
{/if}

<style>
	.tools {
		display: flex;
		gap: 8px;
		margin-bottom: 12px;
	}
	input {
		flex: 1;
	}
	ul {
		list-style: none;
		margin: 0 0 16px;
		padding: 0;
	}
	li a {
		display: grid;
		grid-template-columns: auto 1fr auto;
		align-items: center;
		gap: 14px;
		min-height: 64px;
		padding: 8px 0;
		color: var(--ink);
		text-decoration: none;
	}
	small {
		display: block;
		overflow: hidden;
		color: var(--soft);
		font-size: 14px;
		text-overflow: ellipsis;
		white-space: nowrap;
	}
	.channel {
		margin-left: 8px;
		color: var(--accent);
		font-weight: 500;
		/* On a narrow screen it goes under the name as a whole. */
		white-space: nowrap;
	}
	.when {
		text-align: right;
		font-size: 14px;
	}
	.none {
		padding: 16px 0;
	}
</style>
