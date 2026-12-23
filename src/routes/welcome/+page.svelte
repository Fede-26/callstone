<script lang="ts">
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import { t } from '#lib/i18n.ts';
	import { valid } from '#lib/settings.ts';

	let callsign = $state(app.settings.callsign);
	let wrong = $state(false);

	async function next(event: SubmitEvent) {
		event.preventDefault();
		const clean = callsign.trim().toUpperCase();
		wrong = !clean || !valid('callsign', clean);
		if (wrong) return;
		await app.set({ callsign: clean });
		// The area is already there after an update from a version that did not ask for the callsign.
		if (app.settings.latitude === undefined) goto(resolve('/area'));
		else goto(resolve('/'), { replaceState: true });
	}
</script>

<h1>{t('welcome.title')}</h1>
<p class="soft">{t('welcome.intro')}</p>

<form class="card" onsubmit={next}>
	<h2><label for="callsign">{t('welcome.callsign')}</label></h2>
	<p class="soft">{t('welcome.callsignHint')}</p>
	<p class="notice">{t('welcome.licence')}</p>
	<input
		id="callsign"
		bind:value={callsign}
		placeholder="N0CALL-7"
		autocapitalize="characters"
		autocomplete="off"
		spellcheck="false"
		aria-invalid={wrong}
	/>
	<button class="primary">{t('welcome.continue')}</button>
	{#if wrong}<p class="bad" role="alert">{t('settings.callsign.wrong')}</p>{/if}
</form>

<style>
	p {
		margin-bottom: 16px;
	}
	.notice {
		padding: 12px 14px;
		border-left: 4px solid var(--warn);
		border-radius: 6px;
		background: var(--bg);
	}
	form input {
		width: 9em;
		margin-right: 8px;
		text-transform: uppercase;
	}
	.bad {
		margin: 12px 0 0;
	}
</style>
