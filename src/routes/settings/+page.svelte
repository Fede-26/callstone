<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import { ask } from '#lib/ask.svelte.ts';
	import Field from '#lib/Field.svelte';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import Passcode from '#lib/Passcode.svelte';
	import { t, type Key } from '#lib/i18n.ts';
	import { catalogue, names, pages, type Setting } from '#lib/settings.ts';

	let query = $state('');
	const words = $derived(query.trim().toLowerCase());
	const all = names.map((name) => {
		const setting: Setting = catalogue[name];
		const texts = [name, `${name}.hint`].map((key) => t(`settings.${key}` as Key));
		const { page, advanced, links, sending } = setting;
		return { name, page, advanced, links, sending, text: texts.join(' ') };
	});
	/** Without those that change nothing as the others are now. The search finds them too. */
	const used = $derived(
		all.filter((s) => {
			if (s.links && !s.links.includes(app.settings.tncLink)) return false;
			if (s.sending && !app.settings.tncTransmit) return false;
			// A filter takes the place of the area, and nothing leaves for APRS-IS without a passcode.
			if (s.name === 'radius') return !app.settings.filter;
			if (s.name === 'beaconStatus') return app.settings.beaconMicE;
			return s.name !== 'transmit' || app.passcode;
		})
	);
	const plain = (page: string) => used.filter((s) => s.page === page && !s.advanced);
	const advanced = (page: string) => used.filter((s) => s.page === page && s.advanced);
	const passcode = $derived(
		`${t('passcode.title')} ${t('passcode.hint')}`.toLowerCase().includes(words)
	);
	const found = $derived(all.filter(({ text }) => text.toLowerCase().includes(words)));

	async function clear() {
		if (await ask(t('settings.clear.confirm'), t('confirm.delete'))) app.clear();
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
	<section class="part">
		{#each found as { name } (name)}
			<Field {name} />
		{:else}
			{#if !passcode}<p class="soft">{t('settings.none')}</p>{/if}
		{/each}
		{#if passcode}<Passcode />{/if}
	</section>
{:else}
	{#each pages as page (page)}
		<section class="part">
			<h2>{t(`settings.page.${page}`)}</h2>
			{#each plain(page) as { name } (name)}<Field {name} />{/each}
			{#if page === 'station'}
				<Passcode />
			{:else if page === 'appearance'}
				<a class="item" href={resolve('/legend')}>
					<Icon name="list" />
					<span>{t('legend.title')}</span>
					<Icon name="chevron-right" />
				</a>
			{:else if page === 'connection'}
				<a class="item" href={resolve('/area')}>
					<Icon name="map-search" />
					<span>{t('connections.change')}</span>
					<Icon name="chevron-right" />
				</a>
			{:else if page === 'data'}
				<button class="item" onclick={clear}>
					<Icon name="trash" />
					{t('settings.clear')}
				</button>
			{/if}
			{#if advanced(page).length}
				<details>
					<summary>{t('settings.advanced')}</summary>
					{#each advanced(page) as { name } (name)}<Field {name} />{/each}
				</details>
			{/if}
		</section>
	{/each}
	<section class="part">
		<h2>{t('log.title')}</h2>
		<a class="item" href={resolve('/log')}>
			<Icon name="file-text" />
			<span>{t('settings.log.open')}<small>{t('settings.log.text')}</small></span>
			<Icon name="chevron-right" />
		</a>
	</section>
	<section class="part">
		<h2>{t('settings.about')}</h2>
		<div class="item">
			<Icon name="info-circle" />
			<span>Callstone {app.version}<small>{t('settings.about.text')}</small></span>
		</div>
		<a class="item" href={resolve('/licenses')}>
			<Icon name="license" />
			<span>{t('licenses.title')}</span>
			<Icon name="chevron-right" />
		</a>
	</section>
{/if}

<style>
	input {
		width: 100%;
		margin-bottom: 16px;
	}
	summary {
		padding: 14px 0 6px;
		color: var(--accent);
		font-weight: 500;
	}
</style>
