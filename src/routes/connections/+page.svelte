<script lang="ts">
	import Empty from '#lib/Empty.svelte';
	import { engine } from '#lib/engine.ts';
	import { t } from '#lib/i18n.ts';
</script>

<h1>{t('connections.title')}</h1>
<Empty title={t('connections.empty')} hint={t('connections.emptyHint')} />

<section class="card" aria-live="polite">
	<h2>{t('engine.title')}</h2>
	{#await engine.status()}
		<p class="soft">{t('engine.loading')}</p>
	{:then status}
		<p class="data">{t(`engine.${status.state}`, { version: status.version })}</p>
	{:catch}
		<p>{t('engine.failed')}</p>
	{/await}
</section>
