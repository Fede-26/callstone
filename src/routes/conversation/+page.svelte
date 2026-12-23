<script lang="ts">
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import { age, clock, day, fromCentre } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import { t } from '#lib/i18n.ts';
	import Mark from '#lib/Mark.svelte';
	import {
		addressee,
		bytes,
		failed,
		mark,
		maxBytes,
		progress,
		received,
		writable
	} from '#lib/messages.ts';

	const peer = $derived(page.url.searchParams.get('with') ?? '');
	const station = $derived(app.stations.get(peer));
	const hint = $derived(
		station &&
			[station.position && fromCentre(station.position)?.text, age(station.heard)]
				.filter(Boolean)
				.join(' · ')
	);
	const messages = $derived(
		[...app.messages.values()].filter((m) => m.peer === peer).sort((a, b) => a.id - b.id)
	);
	const unread = $derived(messages.some((m) => m.state === 'unread'));
	/** What is missing before the user can write. */
	const missing = $derived(
		!app.passcode ? 'passcode' : !app.settings.transmit ? 'transmit' : undefined
	);

	let to = $state('');
	let wrong = $state(false);
	let text = $state('');
	const left = $derived(maxBytes - bytes(text));
	let end = $state<HTMLElement>();

	$effect(() => {
		if (unread && !document.hidden) app.read(peer);
	});
	$effect(() => {
		if (messages.length) end?.scrollIntoView({ block: 'end' });
	});

	function open(event: SubmitEvent) {
		event.preventDefault();
		const name = to.trim().toUpperCase();
		wrong = !addressee.test(name) || name === app.settings.callsign;
		if (!wrong) {
			// eslint-disable-next-line svelte/no-navigation-without-resolve -- resolved, with a parameter
			goto(`${resolve('/conversation')}?with=${encodeURIComponent(name)}`, { replaceState: true });
		}
	}

	async function send(event: SubmitEvent) {
		event.preventDefault();
		const clean = text.trim();
		if (!clean || left < 0) return;
		await engine.write({ to: peer, text: clean });
		text = '';
		await app.update();
	}

	async function retry(id: number) {
		await engine.retry({ id });
		await app.update();
	}

	async function remove() {
		if (!confirm(t('conversation.delete.confirm', { peer }))) return;
		await app.deleteConversation(peer);
		history.back();
	}
</script>

<div class="page">
	{#snippet symbol()}<Mark symbol={station?.position?.symbol} />{/snippet}
	{#snippet trash()}
		<button class="round" aria-label={t('conversation.delete')} onclick={remove}>
			<Icon name="trash" />
		</button>
	{/snippet}
	<Header
		title={peer || t('messages.new')}
		back
		{hint}
		mark={station ? symbol : undefined}
		action={messages.length ? trash : undefined}
	/>

	{#if !peer}
		<form onsubmit={open}>
			<label for="to">{t('conversation.to')}</label>
			<div>
				<input
					id="to"
					bind:value={to}
					placeholder="N0CALL-7"
					maxlength="9"
					autocapitalize="characters"
					autocomplete="off"
					spellcheck="false"
					aria-invalid={wrong}
				/>
				<button class="primary">{t('welcome.continue')}</button>
			</div>
			{#if wrong}<p class="bad" role="alert">{t('conversation.to.wrong')}</p>{/if}
		</form>
	{:else}
		<ol aria-live="polite">
			{#each messages as m, i (m.id)}
				{#if !i || day(m.time) !== day(messages[i - 1].time)}
					<li class="day">{day(m.time)}</li>
				{/if}
				<li class={{ mine: !received(m) }}>
					<p>{m.text}</p>
					<small class={{ bad: failed(m) }}>
						{clock(m.time)}
						{#if !received(m)}<Icon name={mark(m)} />{progress(m)}{/if}
					</small>
					{#if failed(m) && !missing}
						<button onclick={() => retry(m.id)}>{t('conversation.retry')}</button>
					{/if}
				</li>
			{:else}
				<li class="soft none">{t('conversation.public')}</li>
			{/each}
		</ol>
		{#if missing}
			<section>
				<p class="soft">{t(`conversation.missing.${missing}`)}</p>
				<a class="button" href={resolve('/settings')}>{t('settings.title')}</a>
			</section>
		{:else}
			<form class="write" onsubmit={send}>
				<input
					bind:value={() => text, (value) => (text = writable(value))}
					placeholder={t('conversation.text')}
					aria-label={t('conversation.text')}
					aria-invalid={left < 0}
					enterkeyhint="send"
					autocomplete="off"
				/>
				<button
					class="round"
					aria-label={t('conversation.send')}
					disabled={!text.trim() || left < 0}
				>
					<Icon name="send" />
				</button>
				{#if left < 20}<small class={{ bad: left < 0 }}>
						{t('conversation.left', { n: left })}
					</small>{/if}
			</form>
		{/if}
	{/if}
	<div bind:this={end}></div>
</div>

<style>
	/* As tall as the screen, so that the field to write is always at the bottom. */
	.page {
		display: flex;
		flex-direction: column;
		min-height: 100%;
	}
	form div {
		display: flex;
		gap: 8px;
		margin-top: 8px;
	}
	form div input {
		flex: 1;
		text-transform: uppercase;
	}
	ol {
		display: grid;
		gap: 12px;
		list-style: none;
		margin: 0 0 16px;
		padding: 0;
	}
	li {
		justify-self: start;
		max-width: 85%;
		overflow-wrap: anywhere;
	}
	li p {
		padding: 9px 14px;
		border-radius: 16px;
		background: var(--bubble);
	}
	.mine {
		display: grid;
		justify-items: end;
		justify-self: end;
	}
	.mine p {
		background: var(--accent-bg);
	}
	.day {
		justify-self: center;
		color: var(--soft);
		font-size: 13px;
	}
	.day::first-letter {
		text-transform: uppercase;
	}
	.none {
		max-width: none;
	}
	small {
		display: flex;
		align-items: center;
		gap: 5px;
		margin-top: 3px;
		color: var(--soft);
		font-size: 13px;
	}
	small :global(.icon) {
		width: 15px;
		height: 15px;
		stroke: currentColor;
	}
	small.bad {
		color: var(--bad);
	}
	li button {
		min-height: 36px;
		padding: 0;
		font-size: 14px;
	}
	.write {
		position: sticky;
		bottom: -24px;
		display: grid;
		grid-template-columns: 1fr auto;
		align-items: center;
		margin-top: auto;
		padding: 4px 0;
		border-top: 1px solid var(--line);
		background: var(--bg);
	}
	.write input {
		border: 0;
	}
	.write button {
		color: var(--accent);
	}
	/* The icons, not their larger touch areas, are in line with the edge of the page. */
	.round {
		margin-right: -13px;
	}
</style>
