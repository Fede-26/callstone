<script lang="ts">
	let { title, hint }: { title: string; hint: string } = $props();
</script>

<section class="card">
	<h2>{title}</h2>
	<p class="soft">{hint}</p>
</section>
