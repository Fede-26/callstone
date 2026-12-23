<script lang="ts">
	import { app } from './app.svelte.ts';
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

<form onsubmit={save}>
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
	form {
		display: grid;
		gap: 8px;
		padding: 12px 0;
		border-top: 1px solid var(--line);
	}
	small {
		display: block;
		color: var(--soft);
		font-size: 14px;
		line-height: 1.35;
	}
	span {
		display: flex;
		gap: 8px;
	}
	input {
		flex: 1;
	}
	form > button {
		justify-self: start;
	}
</style>
