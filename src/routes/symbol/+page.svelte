<script lang="ts">
	import { app } from '#lib/app.svelte.ts';
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
	import Mark from '#lib/Mark.svelte';
	import SymbolList from '#lib/SymbolList.svelte';
	import { describe } from '#lib/symbols.ts';

	const chosen = $derived(app.settings.beaconSymbol);
	/** A letter or a digit takes the place of the table, and only the alternate table has room for it. */
	const alternate = $derived(chosen !== 'auto' && chosen[0] !== '/');
	const plain = $derived(alternate ? `\\${chosen[1]}` : chosen);
	let wrong = $state(false);

	const set = (beaconSymbol: string) => {
		wrong = false;
		return app.set({ beaconSymbol });
	};

	function overlay(event: Event & { currentTarget: HTMLInputElement }) {
		const letter = event.currentTarget.value.trim().toUpperCase();
		if (/^[A-Z0-9]?$/.test(letter)) set((letter || '\\') + chosen[1]);
		else wrong = true;
	}
</script>

<Header title={t('symbol.title')} back />
<p class="soft">{t('symbol.intro')}</p>
<section class="part">
	<div class="item">
		{#if chosen !== 'auto'}<Mark symbol={chosen} />{/if}
		<span aria-live="polite">
			{chosen === 'auto' ? t('settings.beaconSymbol.auto') : describe(chosen).name}
			<small>{chosen === 'auto' ? t('settings.beaconSymbol.hint') : chosen}</small>
		</span>
	</div>
	{#if alternate}
		<div class="item">
			<label for="overlay">{t('symbol.overlay')}<small>{t('symbol.overlay.hint')}</small></label>
			<input
				id="overlay"
				value={chosen[0] === '\\' ? '' : chosen[0]}
				maxlength="1"
				autocapitalize="characters"
				autocomplete="off"
				aria-invalid={wrong}
				onchange={overlay}
			/>
		</div>
		{#if wrong}<p class="bad" role="alert">{t('settings.wrong')}</p>{/if}
	{/if}
	{#if chosen !== 'auto'}
		<button onclick={() => set('auto')}>{t('symbol.auto')}</button>
	{/if}
</section>
<SymbolList value={plain} onpick={set} />

<style>
	p {
		margin-bottom: 16px;
	}
	#overlay {
		justify-self: end;
		width: 3.5em;
		text-align: center;
	}
</style>
