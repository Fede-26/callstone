<script lang="ts">
	import { app } from './app.svelte.ts';
	import { distance } from './format.ts';
	import { has, t, type Key } from './i18n.ts';
	import Select from './Select.svelte';
	import { describe } from './symbols.ts';
	import { catalogue, valid, type Name, type Setting } from './settings.ts';

	let { name }: { name: Name } = $props();
	const s = $derived<Setting>(catalogue[name]);
	const value = $derived(app.settings[name]);
	let wrong = $state(false);

	async function set(next: unknown) {
		wrong = !valid(name, next) || (s.type === 'text' && s.required === true && !next);
		if (wrong || next === value) return;
		await app.set({ [name]: next });
		// Texts on the screen are already in the old language.
		if (name === 'language') location.reload();
	}

	function typed(event: Event & { currentTarget: HTMLInputElement }) {
		const text = event.currentTarget.value.trim();
		if (s.type === 'number') set(text ? Number(text) : NaN);
		else set(s.type === 'text' && s.upper ? text.toUpperCase() : text);
	}

	function option(o: string | number) {
		const key = `settings.${name}.${o}`;
		if (name === 'radius') return distance(Number(o));
		if (name === 'beaconSymbol' && o !== 'auto') return describe(String(o)).name;
		return has(key) ? t(key) : String(o);
	}
</script>

<div>
	<label for={name}>
		{t(`settings.${name}` as Key)}
		<small>{t(`settings.${name}.hint` as Key)}</small>
	</label>
	{#if s.type === 'choice'}
		<Select
			id={name}
			title={t(`settings.${name}` as Key)}
			value={value as string | number}
			options={s.options.map((o) => ({ value: o, label: option(o) }))}
			onselect={set}
		/>
	{:else if s.type === 'toggle'}
		<input
			id={name}
			type="checkbox"
			role="switch"
			checked={value === true}
			onchange={(e) => set(e.currentTarget.checked)}
		/>
	{:else}
		<input
			id={name}
			value={String(value)}
			inputmode={s.type === 'number' ? 'numeric' : 'text'}
			autocapitalize={s.type === 'text' && s.upper ? 'characters' : 'none'}
			autocomplete="off"
			spellcheck="false"
			aria-invalid={wrong}
			onchange={typed}
		/>
	{/if}
	{#if wrong}
		<p class="bad" role="alert">
			{has(`settings.${name}.wrong`) ? t(`settings.${name}.wrong` as Key) : t('settings.wrong')}
		</p>
	{/if}
	{#if value !== s.default && !(s.type === 'text' && s.required)}
		<button onclick={() => set(s.default)}>{t('settings.reset')}</button>
	{/if}
</div>

<style>
	div {
		display: grid;
		grid-template-columns: minmax(0, 1fr) auto;
		align-items: center;
		gap: 4px 16px;
		padding: 12px 0;
	}
	div:not(:first-of-type) {
		border-top: 1px solid var(--line);
	}
	small {
		display: block;
		color: var(--soft);
		font-size: 14px;
		line-height: 1.35;
	}
	input {
		max-width: 44vw;
	}
	input:not([type]) {
		width: 11em;
	}
	[type='checkbox'] {
		appearance: none;
		position: relative;
		width: 52px;
		min-height: 32px;
		padding: 0;
		border-radius: 16px;
		background: var(--line);
	}
	[type='checkbox']::after {
		content: '';
		position: absolute;
		inset: 3px auto 3px 3px;
		width: 24px;
		border-radius: 50%;
		background: #fff;
		transition: translate 0.15s;
	}
	[type='checkbox']:checked {
		background: var(--teal);
	}
	[type='checkbox']:checked::after {
		translate: 20px;
	}
	.bad {
		grid-column: 1 / -1;
	}
	button {
		grid-column: 1 / -1;
		justify-self: start;
		min-height: 36px;
		padding: 0;
		border: 0;
		background: none;
		font-size: 14px;
	}
</style>
