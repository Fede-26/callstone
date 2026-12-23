<script lang="ts">
	import { untrack } from 'svelte';
	import type { Map } from 'maplibre-gl';
	import type { Position } from './engine.ts';
	import { createMap, type View } from './map.ts';
	import Mark from './Mark.svelte';

	let { position }: { position: Position } = $props();
	let map = $state.raw<Map>();

	/** By the digits that the sender hides: the more they are, the wider the area where it can be. */
	const zooms = [13, 12, 10, 7, 5];
	const view = $derived<View>({
		center: [position.longitude, position.latitude],
		zoom: zooms[position.ambiguity]
	});

	function open(container: HTMLElement) {
		let closed = false;
		createMap(
			container,
			untrack(() => view),
			false
		).then((ready) => {
			if (!ready || closed) return ready?.remove();
			map = ready;
		});
		return () => {
			closed = true;
			map?.remove();
		};
	}

	$effect(() => {
		map?.jumpTo(view);
	});
</script>

<!-- The map stays still under the symbol, which is always in the middle. -->
<div class="frame">
	<div class="map" {@attach open}></div>
	<div class="mark"><Mark symbol={position.symbol} /></div>
</div>

<style>
	.frame {
		position: relative;
		height: 200px;
		margin-bottom: 12px;
		overflow: hidden;
		border: 1px solid var(--line);
		border-radius: 14px;
		background: var(--card);
	}
	.map {
		position: absolute;
		inset: 0;
	}
	/* The credits stay on one line. */
	.map :global(.maplibregl-ctrl-attrib) {
		font-size: 10px;
		line-height: 16px;
	}
	.mark {
		position: absolute;
		inset: 0;
		display: grid;
		place-items: center;
		pointer-events: none;
	}
</style>
