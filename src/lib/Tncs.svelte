<script lang="ts">
	import { untrack } from 'svelte';
	import { page } from '$app/state';
	import { app } from './app.svelte.ts';
	import { engine, type Tnc } from './engine.ts';
	import { t } from './i18n.ts';
	import Icon from './Icon.svelte';

	/** The TNCs on Bluetooth, to choose one. In the history, as the lists of Select.svelte. */
	const open = $derived(page.state.searching === true);
	const chosen = $derived(app.settings.tncDevice);
	const link = $derived(app.tnc.state);

	let found = $state.raw<Tnc[]>([]);
	let problem = $state<'permission' | 'off' | 'failed'>();
	let searching = $state(false);

	/** The chosen one first: while it is connected it does not answer to the search. */
	const rows = $derived.by(() => {
		const others = found.filter((tnc) => tnc.address !== chosen?.address);
		const mine = found.find((tnc) => tnc.address === chosen?.address);
		return chosen ? [{ ...chosen, ...mine }, ...others] : others;
	});

	function about(tnc: Partial<Tnc>) {
		const { signal, paired } = tnc;
		return [
			...(tnc.address === chosen?.address
				? [t(link === 'off' ? 'tncs.chosen' : `tncs.${link}`)]
				: []),
			...(paired ? [t('tncs.paired')] : []),
			...(signal === undefined
				? []
				: [t(signal > -65 ? 'tncs.strong' : signal > -80 ? 'tncs.medium' : 'tncs.weak')])
		].join(' · ');
	}

	async function search() {
		if (searching) return;
		searching = true;
		problem = undefined;
		try {
			const answer = await engine.search();
			found = answer.tncs;
			problem = answer.problem;
		} finally {
			searching = false;
		}
	}

	async function choose({ address, name }: { address: string; name: string }) {
		history.back();
		const same = address === chosen?.address;
		if (!same) await app.set({ tncDevice: { address, name } });
		if (link === 'off') await engine.listen({ line: 'tnc', on: true });
		// Another one connects by itself, with the new settings.
		else if (same && link === 'waiting') await engine.reconnect({ line: 'tnc' });
		await app.update();
	}

	async function disconnect() {
		await engine.listen({ line: 'tnc', on: false });
		await app.update();
	}

	function show(dialog: HTMLDialogElement) {
		dialog.showModal();
		// Untracked: search() reads its own state, and each change would start another search.
		untrack(search);
	}
</script>

{#if open}
	<dialog
		{@attach show}
		aria-labelledby="tncs"
		oncancel={(event) => {
			event.preventDefault();
			history.back();
		}}
		onclick={(event) => {
			if (event.target === event.currentTarget) history.back();
		}}
	>
		<h2 id="tncs">{t('tncs.title')}</h2>
		{#each rows as tnc (tnc.address)}
			<button
				class={['item', { chosen: tnc.address === chosen?.address }]}
				onclick={() => choose(tnc)}
			>
				<Icon name="antenna" />
				<span>{tnc.name}<small>{about(tnc)}</small></span>
				{#if tnc.address === chosen?.address}<Icon name="check" />{/if}
			</button>
		{/each}
		<p class="soft" role="status">
			{#if searching}
				{t('tncs.searching')}
			{:else if problem}
				{t(`tncs.${problem}`)}
			{:else if !rows.length}
				{t('tncs.empty')}
			{/if}
		</p>
		<div class="actions">
			{#if link !== 'off'}
				<button class="bad" onclick={disconnect}>{t('tncs.disconnect')}</button>
			{/if}
			<button disabled={searching} onclick={search}>{t('tncs.again')}</button>
			<button onclick={() => history.back()}>{t('tncs.close')}</button>
		</div>
	</dialog>
{/if}

<style>
	h2 {
		margin: 0;
		padding: 12px 24px;
	}
	.item {
		padding: 8px 24px;
	}
	.chosen {
		background: var(--accent-bg);
	}
	p {
		padding: 8px 24px 0;
	}
	.actions {
		display: flex;
		flex-wrap: wrap;
		justify-content: flex-end;
		gap: 0 28px;
		padding: 8px 24px 0;
	}
</style>
