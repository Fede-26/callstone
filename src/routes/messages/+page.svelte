<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from '#lib/app.svelte.ts';
	import Empty from '#lib/Empty.svelte';
	import { age } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
	import Mark from '#lib/Mark.svelte';
	import { conversations, progress, received } from '#lib/messages.ts';

	const list = $derived(conversations(app.messages.values()));
</script>

<Header title={t('messages.title')} />

{#if list.length === 0}
	<Empty title={t('messages.empty')} hint={t('messages.emptyHint')} />
{:else}
	<ul>
		{#each list as { peer, last, unread } (peer)}
			<li>
				<a href="{resolve('/conversation')}?with={encodeURIComponent(peer)}">
					<Mark symbol={app.stations.get(peer)?.position?.symbol} />
					<span class={{ unread }}>
						<b>{peer}</b>
						<small>{received(last) ? '' : `${t('messages.you')} `}{last.text}</small>
					</span>
					<span class="when">
						{age(last.time)}
						{#if unread}
							<i aria-label={t('messages.unread', { n: unread })}>{unread}</i>
						{:else if !received(last)}
							<small>{progress(last)}</small>
						{/if}
					</span>
				</a>
			</li>
		{/each}
	</ul>
{/if}
<a class="button primary" href={resolve('/conversation')}>{t('messages.new')}</a>

<style>
	ul {
		list-style: none;
		margin: 0 0 16px;
		padding: 0;
	}
	li a {
		display: grid;
		grid-template-columns: auto 1fr auto;
		align-items: center;
		gap: 14px;
		min-height: 64px;
		padding: 8px 0;
		border-bottom: 1px solid var(--line);
		color: var(--ink);
		text-decoration: none;
	}
	small {
		display: block;
		overflow: hidden;
		color: var(--soft);
		font-size: 14px;
		text-overflow: ellipsis;
		white-space: nowrap;
	}
	.unread small {
		color: var(--ink);
		font-weight: 600;
	}
	.when {
		display: grid;
		justify-items: end;
		font-size: 14px;
	}
	i {
		min-width: 22px;
		padding: 0 6px;
		border-radius: 11px;
		background: var(--teal);
		color: var(--bg);
		font-style: normal;
		font-weight: 600;
		text-align: center;
	}
</style>
