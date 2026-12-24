<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
	import PointRow from '#lib/PointRow.svelte';
</script>

<Header title={t('points.title')} back />
<p class="soft">{t('points.intro')}</p>
<ul>
	{#each app.points.values() as point (point.name)}
		<li><PointRow {point} /></li>
	{:else}
		<li class="soft">{t('points.none')}</li>
	{/each}
</ul>
<a class="button primary" href={resolve('/point')}>{t('points.new')}</a>

<style>
	ul {
		margin: 12px 0 20px;
		padding: 0;
		list-style: none;
	}
	li {
		padding: 8px 0;
		border-top: 1px solid var(--line);
	}
</style>
