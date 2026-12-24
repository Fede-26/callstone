<script lang="ts">
	import { resolve } from '$app/paths';
	import { app } from './app.svelte.ts';
	import { ask } from './ask.svelte.ts';
	import { engine, type Point } from './engine.ts';
	import { age, clock } from './format.ts';
	import Icon from './Icon.svelte';
	import { t } from './i18n.ts';
	import Mark from './Mark.svelte';

	/** One of the points of the user, with what the others know about it. */
	let { point }: { point: Point } = $props();
	const ending = $derived(point.removed || app.now >= point.until);
	/** Whether it is only a line in this list: nobody else expects anything more from us. */
	const over = $derived(point.owner !== undefined || ending);
	const progress = $derived(
		point.owner
			? t('points.owner', { callsign: point.owner })
			: ending
				? t(app.sends ? 'points.ending' : 'points.ending.offline')
				: point.sent
					? t('points.live', { age: age(point.sent), time: clock(point.until) })
					: t(app.sends ? 'points.waiting' : 'points.waiting.offline', { time: clock(point.until) })
	);

	async function remove() {
		const { name } = point;
		if (!over && point.sent) {
			if (!(await ask(t('points.remove.confirm', { name }), t('points.remove')))) return;
		}
		await engine.unmark({ name });
		await app.update();
	}
</script>

<div class="item">
	<Mark symbol={point.symbol} />
	<span>{point.name}<small aria-live="polite">{progress}</small></span>
</div>
<div class="actions">
	{#if !over}
		<a class="button" href="{resolve('/point')}?name={encodeURIComponent(point.name)}">
			<Icon name="map-pin" />
			{t('points.edit')}
		</a>
	{/if}
	<button onclick={remove}>
		<Icon name="trash" />
		{t(over ? 'points.forget' : 'points.remove')}
	</button>
</div>

<style>
	/* In line with the name, after the symbol. */
	.actions {
		display: flex;
		flex-wrap: wrap;
		gap: 0 24px;
		padding-left: 52px;
	}
</style>
