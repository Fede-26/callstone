<script lang="ts">
	import '../app.css';
	import { resolve } from '$app/paths';
	import { page } from '$app/state';
	import { Capacitor, SystemBars, type SystemBarsStyle } from '@capacitor/core';
	import { goto } from '$app/navigation';
	import { MediaQuery } from 'svelte/reactivity';
	import { app } from '#lib/app.svelte.ts';
	import Confirm from '#lib/Confirm.svelte';
	import { engine } from '#lib/engine.ts';
	import { age } from '#lib/format.ts';
	import { locale, t, type Key } from '#lib/i18n.ts';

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

	/** During the first run there is nowhere else to go. */
	const ready = $derived(app.settings.latitude !== undefined && app.settings.callsign !== '');
	/** What the user turned on, or APRS-IS if nothing is. */
	const lines = $derived.by(() => {
		const used = (['internet', 'tnc'] as const).filter((line) => app[line].state !== 'off');
		return (used.length ? used : (['internet'] as const)).map((line) => {
			const c = app[line];
			const n = c.state === 'waiting' ? Math.max(0, Math.ceil((c.retry - app.now) / 1000)) : 0;
			// With both there is room only for the names, and for what is wrong.
			const text =
				used.length < 2
					? t(line === 'tnc' && c.state !== 'off' ? `link.tnc.${c.state}` : `link.${c.state}`, {
							n
						})
					: t(`link.${line}`) +
						(c.state === 'connected' ? '' : `: ${t(`link.short.${c.state}` as Key, { n })}`);
			return { line, state: c.state, text };
		});
	});

	const dark = new MediaQuery('(prefers-color-scheme: dark)');
	document.documentElement.lang = locale;
	$effect(() => {
		const { theme, accent } = app.settings;
		document.documentElement.dataset.theme = theme;
		document.documentElement.dataset.accent = accent;
		// The name is that of the background: the icons have the opposite colour.
		const style = { system: 'DEFAULT', light: 'LIGHT', dark: 'DARK' }[theme] as SystemBarsStyle;
		// Read to run again when the phone changes theme: Capacitor would keep the old colour of the icons.
		void dark.current;
		if (Capacitor.isNativePlatform()) SystemBars.setStyle({ style });
	});
	$effect(() => app.follow());
	$effect(() => {
		const listener = engine.addListener('conversation', ({ peer }) =>
			// eslint-disable-next-line svelte/no-navigation-without-resolve -- resolved, with a parameter
			goto(`${resolve('/conversation')}?with=${encodeURIComponent(peer)}`)
		);
		return () => listener.then((l) => l.remove());
	});
	/** Whoever sends their position must always see it. */
	const sending = $derived(
		app.settings.beacon.mode !== 'off' &&
			!app.missing &&
			(app.internet.state !== 'off' || app.tnc.state !== 'off')
	);
	const unread = $derived([...app.messages.values()].filter((m) => m.state === 'unread').length);
</script>

<svelte:head>
	<title>{here ? `${here.name} · Callstone` : 'Callstone'}</title>
</svelte:head>

<Confirm />
<div class="shell">
	<main>{@render children()}</main>
	{#if ready}
		<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- resolved in the list above -->
		<a class="link" href={sections[3].href} data-sveltekit-replacestate>
			{#each lines as { line, state, text } (line)}
				<span class={state}><i></i>{text}</span>
			{/each}
			{#if sending}
				<span>
					{app.beaconSent ? t('link.beacon', { age: age(app.beaconSent) }) : t('link.beacon.on')}
				</span>
			{/if}
		</a>
		<nav aria-label={t('nav.label')}>
			{#each sections as s (s.href)}
				<!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- resolved in the list above -->
				<a href={s.href} aria-current={s === here ? 'page' : undefined} data-sveltekit-replacestate>
					<svg viewBox="0 0 24 24" aria-hidden="true"><path d={s.icon} /></svg>
					{s.name}
					{#if s === sections[2] && unread}
						<i aria-label={t('messages.unread', { n: unread })}>{unread}</i>
					{/if}
				</a>
			{/each}
		</nav>
	{/if}
</div>

<style>
	.shell {
		height: 100%;
		display: grid;
		grid-template-rows: minmax(0, 1fr) auto auto;
	}
	main {
		position: relative;
		overflow-y: auto;
		padding: calc(16px + var(--top)) calc(16px + var(--right)) 24px calc(16px + var(--left));
	}
	/* Always in sight: it says whether the data on the screen is alive. */
	.link {
		display: flex;
		align-items: center;
		justify-content: center;
		gap: 16px;
		min-height: 32px;
		border-top: 1px solid var(--line);
		color: var(--soft);
		font-size: 13px;
		text-decoration: none;
	}
	.link span {
		display: flex;
		align-items: center;
		gap: 8px;
	}
	.link i {
		width: 9px;
		height: 9px;
		border-radius: 50%;
		background: var(--soft);
	}
	.connected i {
		background: var(--good);
	}
	.connecting i,
	.waiting i {
		background: var(--warn);
	}
	nav {
		display: flex;
		padding: 0 calc(4px + var(--right)) calc(6px + var(--bottom)) calc(4px + var(--left));
	}
	nav a {
		position: relative;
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
	nav i {
		position: absolute;
		top: 2px;
		left: calc(50% + 6px);
		min-width: 18px;
		padding: 0 5px;
		border-radius: 9px;
		background: var(--accent);
		color: var(--bg);
		font-size: 11px;
		font-style: normal;
		font-weight: 600;
		line-height: 18px;
		text-align: center;
	}
	nav a[aria-current] {
		color: var(--accent);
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
		.shell:has(nav) {
			grid-template: minmax(0, 1fr) auto / auto minmax(0, 1fr);
		}
		nav {
			grid-area: 1 / 1 / 3 / 2;
			flex-direction: column;
			gap: 4px;
			width: calc(104px + var(--left));
			border-right: 1px solid var(--line);
			padding: calc(12px + var(--top)) 8px calc(12px + var(--bottom)) calc(8px + var(--left));
		}
		nav a {
			flex: none;
		}
		.shell:has(nav) main {
			grid-area: 1 / 2;
			padding-left: 16px;
		}
		.link {
			grid-area: 2 / 2;
			padding-bottom: var(--bottom);
		}
	}
</style>
