<script lang="ts">
	import Empty from '#lib/Empty.svelte';
	import { t } from '#lib/i18n.ts';
</script>

<h1>{t('stations.title')}</h1>
<Empty title={t('stations.empty')} hint={t('stations.emptyHint')} />
