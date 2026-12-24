<script lang="ts">
	import { page } from '$app/state';
	import { question } from './ask.svelte.ts';
	import { t } from './i18n.ts';

	/** The question of ask(). In the history, as the lists of Select.svelte. */
	const asked = $derived(page.state.asking ? question() : undefined);

	function close(answer: boolean) {
		if (asked) asked.answer = answer;
		history.back();
	}
</script>

{#if asked}
	<dialog
		{@attach (dialog) => dialog.showModal()}
		aria-labelledby="question"
		oncancel={(event) => {
			event.preventDefault();
			close(false);
		}}
		onclick={(event) => {
			if (event.target === event.currentTarget) close(false);
		}}
	>
		<div>
			<p id="question">{asked.text}</p>
			<p class="actions">
				<!-- First, so it has the focus: Enter by mistake changes nothing. -->
				<button onclick={() => close(false)}>{t('confirm.no')}</button>
				<button class="bad" onclick={() => close(true)}>{asked.yes}</button>
			</p>
		</div>
	</dialog>
{/if}

<style>
	div {
		padding: 16px 24px 0;
	}
	.actions {
		display: flex;
		flex-wrap: wrap;
		justify-content: flex-end;
		gap: 0 28px;
		margin-top: 12px;
	}
</style>
