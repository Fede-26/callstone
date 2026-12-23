<script lang="ts">
	import { resolve } from '$app/paths';
	import { t } from './i18n.ts';

	let { title, back = false }: { title: string; back?: boolean } = $props();
</script>

<header>
	{#if back}
		<button class="round" aria-label={t('back')} onclick={() => history.back()}>
			<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 5l-7 7 7 7" /></svg>
		</button>
	{/if}
	<h1>{title}</h1>
	{#if !back}
		<a class="round" href={resolve('/settings')} aria-label={t('settings.title')}>
			<svg viewBox="0 0 24 24" aria-hidden="true">
				<path
					d="M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0 2 2 0 1 0-4 0M7 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0"
				/>
			</svg>
		</a>
	{/if}
</header>

<style>
	header {
		display: flex;
		align-items: center;
		gap: 8px;
		margin-bottom: 16px;
	}
	/* The arrow, not its larger touch area, is in line with the text below. */
	button {
		margin-left: -14px;
	}
	a {
		margin-right: -13px;
	}
	h1 {
		flex: 1;
		margin: 0;
		overflow-wrap: anywhere;
	}
</style>
