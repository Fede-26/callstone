<script lang="ts">
	import '../app.css';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { locale, t } from '#lib/i18n.ts';

	let { children } = $props();

	const sections = [
		{
			href: resolve('/'),
			name: t('map.title'),
			icon: 'M9 4 3 6.5v13L9 17l6 3 6-2.5v-13L15 7zM9 4v13M15 7v13'
		},
		{
			href: resolve('/stations'),
			name: t('stations.title'),
			icon: 'M12 11v10M8.5 14.5a5 5 0 0 1 0-7M15.5 7.5a5 5 0 0 1 0 7M5.5 17.5a9 9 0 0 1 0-13M18.5 4.5a9 9 0 0 1 0 13'
		},
		{
			href: resolve('/messages'),
			name: t('messages.title'),
			icon: 'M4 5h16v11H10l-4 4v-4H4zM8 9h8M8 12h5'
		},
		{
			href: resolve('/connections'),
			name: t('connections.title'),
			icon: 'M9 3v5M15 3v5M6 8h12v3a6 6 0 0 1-12 0zM12 17v4'
		}
	];
	const here = $derived(sections.find((s) => s.href === page.url.pathname));

	document.documentElement.lang = locale;
</script>

<svelte:head>
	<title>{here ? `${here.name} · Callstone` : 'Callstone'}</title>
</svelte:head>

<div class="shell">
	<main>{@render children()}</main>
	<nav aria-label={t('nav.label')}>
		{#each sections as s (s.href)}
			<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- resolved in the list above -->
			<a href={s.href} aria-current={s === here ? 'page' : undefined}>
				<svg viewBox="0 0 24 24" aria-hidden="true"><path d={s.icon} /></svg>
				{s.name}
			</a>
		{/each}
	</nav>
</div>

<style>
	.shell {
		height: 100%;
		display: grid;
		grid-template-rows: minmax(0, 1fr) auto;
	}
	main {
		overflow-y: auto;
		padding: calc(24px + var(--top)) calc(16px + var(--right)) 24px calc(16px + var(--left));
	}
	nav {
		display: flex;
		background: var(--card);
		border-top: 1px solid var(--line);
		padding: 6px calc(4px + var(--right)) calc(6px + var(--bottom)) calc(4px + var(--left));
	}
	a {
		flex: 1 1 0;
		display: flex;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		gap: 2px;
		min-height: 52px;
		border-radius: 10px;
		color: var(--soft);
		font-size: 12px;
		text-decoration: none;
	}
	a[aria-current] {
		background: var(--teal-bg);
		color: var(--teal);
		font-weight: 600;
	}
	svg {
		width: 22px;
		height: 22px;
		fill: none;
		stroke: currentColor;
		stroke-width: 1.7;
		stroke-linecap: round;
		stroke-linejoin: round;
	}
	/* Tablets and phones on their side: the sections move to the left. */
	@media (min-width: 720px) {
		.shell {
			grid-template: minmax(0, 1fr) / auto minmax(0, 1fr);
		}
		nav {
			order: -1;
			flex-direction: column;
			gap: 4px;
			width: calc(104px + var(--left));
			border-top: 0;
			border-right: 1px solid var(--line);
			padding: calc(12px + var(--top)) 8px calc(12px + var(--bottom)) calc(8px + var(--left));
		}
		a {
			flex: none;
		}
	}
</style>
