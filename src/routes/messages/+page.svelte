<script lang="ts">
	import Empty from '#lib/Empty.svelte';
	import { t } from '#lib/i18n.ts';
</script>

<h1>{t('messages.title')}</h1>
<Empty title={t('messages.empty')} hint={t('messages.emptyHint')} />
