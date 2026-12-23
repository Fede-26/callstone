<script lang="ts">
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
	import text from '../../../THIRD_PARTY.md?raw';
</script>

<Header title={t('licenses.title')} back />
<p>{t('licenses.own')}</p>
<pre class="card data">{text}</pre>

<style>
	pre {
		margin-top: 16px;
		white-space: pre-wrap;
	}
</style>
