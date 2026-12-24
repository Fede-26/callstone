<script lang="ts">
	import { app } from '#lib/app.svelte.ts';
	import { engine, type Heard } from '#lib/engine.ts';
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
	import { join } from '#lib/packets.ts';
	import Select from '#lib/Select.svelte';

	const ways = ['all', 'radio', 'internet'] as const;
	let packets = $state.raw<Heard[]>([]);
	let way = $state<(typeof ways)[number]>('all');
	let shown = $state(100);
	let asking = false;

	const found = $derived(
		way === 'all' ? packets : packets.filter((p) => p.onAir === (way === 'radio'))
	);
	const clock = (time: number) => new Date(time).toLocaleTimeString('it', { hour12: false });

	async function ask() {
		// A slow answer must not add the same packets twice.
		if (asking) return;
		asking = true;
		try {
			const fresh = (await engine.packets({ after: packets[0]?.id ?? 0 })).packets;
			if (fresh.length) packets = join(packets, fresh);
		} finally {
			asking = false;
		}
	}

	// The clock of the app ticks once a second while it is on the screen.
	$effect(() => {
		void app.now;
		ask();
	});
</script>

<Header title={t('packets.title')} back />
<p class="soft">{t('packets.hint')}</p>
<Select
	title={t('packets.way')}
	value={way}
	options={ways.map((w) => ({ value: w, label: t(`packets.way.${w}`) }))}
	onselect={(w) => (way = w)}
/>
<ul>
	{#each found.slice(0, shown) as p (p.id)}
		<li>
			<small class={{ radio: p.onAir }}>
				{[
					clock(p.time),
					t(p.onAir ? 'packets.way.radio' : 'packets.way.internet'),
					...(p.sent ? [t('packets.sent')] : []),
					...(p.gateway ? [t('packets.gateway', { gateway: p.gateway })] : [])
				].join(' · ')}
			</small>
			<span class="data">{p.text}</span>
		</li>
	{:else}
		<li class="soft">{t('packets.empty')}</li>
	{/each}
</ul>
{#if found.length > shown}
	<button onclick={() => (shown += 200)}>{t('stations.more', { n: found.length - shown })}</button>
{/if}

<style>
	p {
		margin-bottom: 16px;
	}
	ul {
		list-style: none;
		margin: 12px 0 16px;
		padding: 0;
	}
	li {
		padding: 8px 0;
		border-top: 1px solid var(--line);
	}
	small {
		display: block;
		color: var(--soft);
	}
	.radio {
		color: var(--accent);
	}
	.data {
		font-size: 13px;
		overflow-wrap: anywhere;
		white-space: pre-wrap;
	}
</style>
