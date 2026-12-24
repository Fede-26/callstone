<script lang="ts">
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
	import SymbolList from '#lib/SymbolList.svelte';
</script>

<Header title={t('legend.title')} back />
<SymbolList />
