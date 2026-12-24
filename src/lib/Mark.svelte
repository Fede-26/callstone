<script lang="ts">
	import { app } from './app.svelte.ts';
	import { describe, sheet } from './symbols.ts';

	/** With [original] it shows the classic drawing, whatever the settings say. */
	let { symbol = '//', original: classic = false }: { symbol?: string; original?: boolean } =
		$props();
	const s = $derived(describe(symbol));
	const original = $derived(
		classic || app.settings.symbols === 'original' ? s.original : undefined
	);
	const cell = (n: number, column: number, row: number) =>
		`background-image: url(${sheet(n)}); background-position: ${-column * 32}px ${-row * 32}px`;
	const overlay = $derived(s.overlay.charCodeAt(0) - 33);
</script>

{#if classic && !original}
	<!-- The few trademarks have no drawing here. -->
	<span></span>
{:else if original}
	<span class="original" role="img" aria-label={s.name}>
		<i style={cell(original.sheet, original.column, original.row)}></i>
		{#if s.overlay}
			<i style={cell(2, overlay % 16, Math.floor(overlay / 16))}></i>
		{/if}
	</span>
{:else}
	<span class="mark" style:background={s.color} role="img" aria-label={s.name}>
		<svg viewBox="0 0 24 24" aria-hidden="true">
			{#each s.paths as path, i (i)}
				{#if typeof path === 'string'}
					<path d={path} />
				{:else}
					<path stroke-width={path[0]} d={path[1]} />
				{/if}
			{/each}
		</svg>
		{#if s.overlay}<b>{s.overlay}</b>{/if}
	</span>
{/if}

<style>
	span {
		position: relative;
		flex: none;
		display: grid;
		place-items: center;
		width: 36px;
		height: 36px;
	}
	.mark {
		border-radius: 12px;
		color: #fff;
	}
	svg {
		width: 22px;
		height: 22px;
		fill: none;
		stroke: currentColor;
		stroke-width: 2;
		stroke-linecap: round;
		stroke-linejoin: round;
	}
	b {
		position: absolute;
		right: -6px;
		bottom: -6px;
		min-width: 17px;
		border: 1px solid var(--line);
		border-radius: 7px;
		background: #fff;
		color: #1b1c1a;
		font:
			700 11px/15px ui-monospace,
			monospace;
		text-align: center;
	}
	i {
		position: absolute;
		inset: 2px;
		background-size: 512px 192px;
	}
</style>
