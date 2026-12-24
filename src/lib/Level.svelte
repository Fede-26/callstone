<script lang="ts">
	import { engine } from '#lib/engine.ts';
	import Icon from '#lib/Icon.svelte';
	import { t } from '#lib/i18n.ts';
	import { loudness } from '#lib/loudness.ts';

	let level = $state(0);
	const { width, verdict } = $derived(loudness(level));

	$effect(() => {
		const timer = setInterval(async () => (level = (await engine.level()).level), 500);
		return () => clearInterval(timer);
	});
</script>

<div class="item">
	<Icon name="radar" />
	<span>
		{t('connections.level')}
		<small>{t(`connections.level.${verdict}`)}</small>
		<span
			class={['bar', verdict]}
			role="meter"
			aria-label={t('connections.level')}
			aria-valuemin="0"
			aria-valuemax="100"
			aria-valuenow={level}
		>
			<span style:width="{width}%"></span>
		</span>
	</span>
</div>

<style>
	.bar {
		display: block;
		height: 8px;
		margin-top: 8px;
		border-radius: 4px;
		background: var(--line);
		overflow: hidden;
	}
	.bar span {
		display: block;
		height: 100%;
		background: var(--good);
		transition: width 0.3s;
	}
	.low span {
		background: var(--warn);
	}
	.high span {
		background: var(--bad);
	}
</style>
