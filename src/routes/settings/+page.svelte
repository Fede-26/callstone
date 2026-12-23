<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import Field from '#lib/Field.svelte';
	import Header from '#lib/Header.svelte';
	import Passcode from '#lib/Passcode.svelte';
	import { t, type Key } from '#lib/i18n.ts';
	import { catalogue, names, pages, type Setting } from '#lib/settings.ts';

	let query = $state('');
	const words = $derived(query.trim().toLowerCase());
	const all = names.map((name) => {
		const setting: Setting = catalogue[name];
		const texts = [name, `${name}.hint`].map((key) => t(`settings.${key}` as Key));
		return { name, page: setting.page, advanced: setting.advanced, text: texts.join(' ') };
	});
	const plain = (page: string) => all.filter((s) => s.page === page && !s.advanced);
	const advanced = (page: string) => all.filter((s) => s.page === page && s.advanced);
	const passcode = $derived(
		`${t('passcode.title')} ${t('passcode.hint')}`.toLowerCase().includes(words)
	);
	const found = $derived(all.filter(({ text }) => text.toLowerCase().includes(words)));

	function clear() {
		if (confirm(t('settings.clear.confirm'))) app.clear();
	}
</script>

<Header title={t('settings.title')} back />

<input
	type="search"
	bind:value={query}
	placeholder={t('settings.search')}
	aria-label={t('settings.search')}
/>

{#if words}
	<section class="card">
		{#each found as { name } (name)}
			<Field {name} />
		{:else}
			{#if !passcode}<p class="soft">{t('settings.none')}</p>{/if}
		{/each}
		{#if passcode}<Passcode />{/if}
	</section>
{:else}
	{#each pages as page (page)}
		<section class="card">
			<h2>{t(`settings.page.${page}`)}</h2>
			{#each plain(page) as { name } (name)}<Field {name} />{/each}
			{#if page === 'station'}
				<Passcode />
			{:else if page === 'appearance'}
				<a class="button" href={resolve('/legend')}>{t('legend.title')}</a>
			{:else if page === 'connection'}
				<a class="button" href={resolve('/area')}>{t('connections.change')}</a>
			{:else if page === 'data'}
				<button onclick={clear}>{t('settings.clear')}</button>
			{/if}
			{#if advanced(page).length}
				<details>
					<summary>{t('settings.advanced')}</summary>
					{#each advanced(page) as { name } (name)}<Field {name} />{/each}
				</details>
			{/if}
		</section>
	{/each}
	<section class="card">
		<h2>{t('log.title')}</h2>
		<p class="soft">{t('settings.log.text')}</p>
		<a class="button" href={resolve('/log')}>{t('settings.log.open')}</a>
	</section>
	<section class="card">
		<h2>{t('settings.about')}</h2>
		<p>Callstone {app.version}</p>
		<p class="soft">{t('settings.about.text')}</p>
		<a class="button" href={resolve('/licenses')}>{t('licenses.title')}</a>
	</section>
{/if}

<style>
	input {
		width: 100%;
		margin-bottom: 16px;
	}
	summary {
		padding: 14px 0 6px;
		color: var(--teal);
		font-weight: 600;
	}
	.button {
		margin-top: 8px;
	}
</style>
