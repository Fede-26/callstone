<script lang="ts">
	import Empty from '#lib/Empty.svelte';
	import Header from '#lib/Header.svelte';
	import { t } from '#lib/i18n.ts';
</script>

<Header title={t('messages.title')} />
<Empty title={t('messages.empty')} hint={t('messages.emptyHint')} />
