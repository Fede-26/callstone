<script lang="ts">
	import { app } from './app.svelte.ts';
	import Icon from './Icon.svelte';
	import { t } from './i18n.ts';

	let value = $state('');
	let wrong = $state(false);

	async function save(event: SubmitEvent) {
		event.preventDefault();
		wrong = !/^\d{1,5}$/.test(value.trim()) || Number(value) > 32767;
		if (wrong) return;
		await app.setPasscode(Number(value));
		value = '';
	}
</script>

<form class="item" onsubmit={save}>
	<Icon name="key" />
	<label for="passcode">
		{t('passcode.title')}
		<small>{t(app.passcode ? 'passcode.saved' : 'passcode.hint')}</small>
	</label>
	{#if app.passcode}
		<button type="button" onclick={() => app.setPasscode()}>{t('passcode.remove')}</button>
	{:else}
		<span>
			<input
				id="passcode"
				type="password"
				inputmode="numeric"
				autocomplete="off"
				bind:value
				aria-invalid={wrong}
			/>
			<button>{t('passcode.save')}</button>
		</span>
	{/if}
	{#if wrong}<p class="bad" role="alert">{t('passcode.wrong')}</p>{/if}
</form>

<style>
	/* Under the text: next to it there is no room for a field and its button. */
	span,
	.bad {
		grid-column: 2 / -1;
	}
	span {
		display: flex;
		gap: 16px;
	}
	input {
		flex: 1;
	}
</style>
