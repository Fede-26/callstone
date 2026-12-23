<script lang="ts">
	import icons from './icons.json';

	let { name }: { name: keyof typeof icons } = $props();
</script>

<!-- Only an outline, in the accent colour: the filled squares are for the APRS symbols. -->
<svg class="icon" viewBox="0 0 24 24" aria-hidden="true"><path d={icons[name]} /></svg>
