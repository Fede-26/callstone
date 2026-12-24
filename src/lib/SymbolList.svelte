<script lang="ts">
	import { app } from './app.svelte.ts';
	import { has, t } from './i18n.ts';
	import Mark from './Mark.svelte';
	import { categories, legend } from './symbols.ts';

	/** With [onpick] every symbol is a button, on its own even if it shares an icon. [value] is the one in use. */
	let { value, onpick }: { value?: string; onpick?: (symbol: string) => void } = $props();
	const drawn = $derived(app.settings.symbols === 'original');

	let query = $state('');
	const words = $derived(query.trim().toLowerCase());
	const all = $derived(
		legend(drawn || onpick !== undefined).map((entry) => {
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

{#snippet row(symbols: string[], name: string, hint: string)}
	<Mark symbol={symbols[0]} />
	<span>
		{name}{#if hint}<small>{hint}</small>{/if}
	</span>
	{#if onpick && !drawn}<Mark symbol={symbols[0]} original />{/if}
	<code>{symbols.join('  ')}</code>
{/snippet}

<input
	type="search"
	bind:value={query}
	placeholder={t('legend.search')}
	aria-label={t('legend.search')}
/>

{#if !words && !onpick}
	<section class="overlay">
		<Mark symbol="D&" />
		<p>{t('legend.overlay')}</p>
	</section>
{/if}
{#each groups as { category, entries } (category)}
	<section class="part">
		<h2>{t(`legend.${category}`)}</h2>
		<ul>
			{#each entries as { symbols, name, hint } (symbols[0])}
				<li>
					{#if onpick}
						<button aria-pressed={symbols[0] === value} onclick={() => onpick(symbols[0])}>
							{@render row(symbols, name, hint)}
						</button>
					{:else}
						<div>{@render row(symbols, name, hint)}</div>
					{/if}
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
		margin-bottom: 20px;
	}
	ul {
		list-style: none;
		margin: 0;
		padding: 0;
	}
	li > * {
		display: flex;
		align-items: center;
		gap: 14px;
		width: 100%;
		min-height: 52px;
		padding: 6px 0;
		color: inherit;
		font-weight: inherit;
		text-align: left;
	}
	li span {
		flex: 1;
	}
	[aria-pressed='true'] {
		color: var(--accent);
		font-weight: 600;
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
