<script lang="ts">
	import { app } from '#lib/app.svelte.ts';
	import { engine, type LogLine } from '#lib/engine.ts';
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';

	let lines = $state.raw<LogLine[]>([]);
	let copied = $state(false);

	const clock = (time: number) =>
		new Date(time).toLocaleTimeString('it', { hour12: false }) +
		`.${String(time % 1000).padStart(3, '0')}`;
	const shown = $derived(lines.toReversed().map((l) => `${clock(l.time)}  ${l.text}`));

	// The clock of the app ticks once a second while it is on the screen.
	$effect(() => {
		void app.now;
		engine.log().then((log) => (lines = log.lines));
	});

	async function copy() {
		const system = `Callstone ${app.version}\n${navigator.userAgent}`;
		await navigator.clipboard.writeText([system, ...shown.toReversed()].join('\n'));
		copied = true;
	}
</script>

<Header title={t('log.title')} back />
<p class="soft">{t('log.hint')}</p>
<button onclick={copy} disabled={!lines.length}>{t(copied ? 'log.copied' : 'log.copy')}</button>
{#if lines.length}
	<pre class="card data">{shown.join('\n')}</pre>
{:else}
	<p class="soft">{t('log.empty')}</p>
{/if}

<style>
	p {
		margin-bottom: 16px;
	}
	pre {
		margin-top: 16px;
		padding: 14px;
		font-size: 12px;
		white-space: pre-wrap;
	}
</style>
