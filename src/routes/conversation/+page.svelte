<script lang="ts">
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import { age } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
	import {
		addressee,
		bytes,
		failed,
		maxBytes,
		progress,
		received,
		writable
	} from '#lib/messages.ts';

	const peer = $derived(page.url.searchParams.get('with') ?? '');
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

<Header title={peer || t('messages.new')} back />

{#if !peer}
	<form class="card" onsubmit={open}>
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
		{#each messages as m (m.id)}
			<li class={{ mine: !received(m) }}>
				<p>{m.text}</p>
				<small class={{ bad: failed(m) }}>
					{age(m.time)}{received(m) ? '' : ` · ${progress(m)}`}
				</small>
				{#if failed(m) && !missing}
					<button onclick={() => retry(m.id)}>{t('conversation.retry')}</button>
				{/if}
			</li>
		{:else}
			<li class="soft none">{t('conversation.public')}</li>
		{/each}
	</ol>
	{#if messages.length}
		<button class="remove" onclick={remove}>{t('conversation.delete')}</button>
	{/if}
	{#if missing}
		<section class="card">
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
			<button class="primary" disabled={!text.trim() || left < 0}>{t('conversation.send')}</button>
			{#if left < 20}<small class={{ bad: left < 0 }}>
					{t('conversation.left', { n: left })}
				</small>{/if}
		</form>
	{/if}
{/if}
<div bind:this={end}></div>

<style>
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
		gap: 10px;
		list-style: none;
		margin: 0 0 16px;
		padding: 0;
	}
	li {
		justify-self: start;
		max-width: 85%;
		padding: 10px 14px;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
		overflow-wrap: anywhere;
	}
	.mine {
		justify-self: end;
		background: var(--teal-bg);
	}
	.none {
		max-width: none;
	}
	small {
		color: var(--soft);
		font-size: 13px;
	}
	small.bad {
		color: var(--bad);
	}
	li button {
		display: flex;
		margin-top: 6px;
	}
	.remove {
		margin-bottom: 16px;
		border: 0;
		padding: 0;
		background: none;
		font-size: 14px;
	}
	.write {
		position: sticky;
		bottom: -24px;
		display: grid;
		grid-template-columns: 1fr auto;
		gap: 4px 8px;
		padding: 12px 0;
		background: var(--bg);
	}
</style>
