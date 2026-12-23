<script lang="ts">
	import { app } from '#lib/app.svelte.ts';
	import Header from '#lib/Header.svelte';
	import { has, t } from '#lib/i18n.ts';
	import Mark from '#lib/Mark.svelte';
	import { categories, legend } from '#lib/symbols.ts';

	let query = $state('');
	const words = $derived(query.trim().toLowerCase());
	const all = $derived(
		legend(app.settings.symbols === 'original').map((entry) => {
			const hint = `${entry.key}.hint`;
			return { ...entry, hint: has(hint) ? t(hint) : '' };
		})
	);
	const found = $derived(
		all.filter(({ name, hint, symbols }) =>
			[name, hint, ...symbols].some((text) => text.toLowerCase().includes(words))
		)
	);
	const groups = $derived(
		categories
			.map((category) => ({ category, entries: found.filter((e) => e.category === category) }))
			.filter(({ entries }) => entries.length)
	);
</script>

<Header title={t('legend.title')} back />
<input
	type="search"
	bind:value={query}
	placeholder={t('legend.search')}
	aria-label={t('legend.search')}
/>

{#if !words}
	<section class="card overlay">
		<Mark symbol="D&" />
		<p>{t('legend.overlay')}</p>
	</section>
{/if}
{#each groups as { category, entries } (category)}
	<section class="card">
		<h2>{t(`legend.${category}`)}</h2>
		<ul>
			{#each entries as { symbols, name, hint } (symbols[0])}
				<li>
					<Mark symbol={symbols[0]} />
					<span>
						{name}{#if hint}<small>{hint}</small>{/if}
					</span>
					<code>{symbols.join('  ')}</code>
				</li>
			{/each}
		</ul>
	</section>
{/each}
{#if !found.length}<p class="soft">{t('legend.none')}</p>{/if}

<style>
	input {
		width: 100%;
		margin-bottom: 16px;
	}
	.overlay {
		display: flex;
		align-items: center;
		gap: 20px;
	}
	ul {
		list-style: none;
		margin: 0;
		padding: 0;
	}
	li {
		display: grid;
		grid-template-columns: auto 1fr auto;
		align-items: center;
		gap: 14px;
		min-height: 52px;
		padding: 6px 0;
	}
	li + li {
		border-top: 1px solid var(--line);
	}
	small {
		display: block;
		color: var(--soft);
		font-size: 14px;
		line-height: 1.35;
	}
	code {
		max-width: 7em;
		color: var(--soft);
		font-size: 13px;
		text-align: right;
		white-space: pre-wrap;
	}
</style>
