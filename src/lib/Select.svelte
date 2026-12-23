<script lang="ts" generics="T extends string | number">
	import { pushState } from '$app/navigation';
	import { page } from '$app/state';

	let {
		value,
		options,
		onselect,
		title,
		id,
		accents = false
	}: {
		value: T;
		options: { value: T; label: string }[];
		onselect: (value: T) => void;
		title: string;
		id?: string;
		/** The values are accents: each shows its colour. */
		accents?: boolean;
	} = $props();

	const uid = $props.id();
	// In the history, so the back button of the phone closes the list and stays on the page.
	const open = $derived(page.state.choosing === uid);

	/** Browsers report a click also when an arrow key moves the selection. */
	let moving = false;

	function choose(next: T) {
		// The history changes later: a new choice that reloads the page must wait for it.
		addEventListener('popstate', () => onselect(next), { once: true });
		history.back();
	}

	function show(dialog: HTMLDialogElement) {
		dialog.showModal();
		dialog.querySelector<HTMLElement>(':checked')?.focus();
	}
</script>

<button
	type="button"
	{id}
	class="field"
	aria-haspopup="dialog"
	aria-label="{title}: {options.find((o) => o.value === value)?.label}"
	onclick={() => pushState('', { choosing: uid })}
>
	{#if accents}<i data-accent={value}></i>{/if}
	<span>{options.find((o) => o.value === value)?.label}</span>
	<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10l5 5 5-5" /></svg>
</button>

{#if open}
	<dialog
		{@attach show}
		aria-label={title}
		oncancel={(event) => {
			event.preventDefault();
			history.back();
		}}
		onclick={(event) => {
			if (event.target === event.currentTarget) history.back();
		}}
	>
		<fieldset>
			<legend>{title}</legend>
			{#each options as option (option.value)}
				<label data-accent={accents ? option.value : undefined}>
					<!-- On click, so that the option in use closes the list too. -->
					<input
						type="radio"
						name={uid}
						checked={option.value === value}
						onkeydown={(event) => {
							moving = event.key.startsWith('Arrow');
							if (event.key === 'Enter') choose(option.value);
						}}
						onclick={() => {
							if (!moving) choose(option.value);
							moving = false;
						}}
					/>
					{#if accents}<i></i>{/if}
					{option.label}
				</label>
			{/each}
		</fieldset>
	</dialog>
{/if}

<style>
	.field {
		justify-content: space-between;
		max-width: 44vw;
		color: var(--soft);
		font-weight: 400;
		text-align: right;
	}
	i {
		flex: none;
		width: 20px;
		height: 20px;
		border-radius: 50%;
		background: var(--accent);
	}
	svg {
		flex: none;
		width: 20px;
		height: 20px;
		margin-right: -6px;
		fill: none;
		stroke: var(--soft);
		stroke-width: 2;
		stroke-linecap: round;
		stroke-linejoin: round;
	}
	dialog {
		width: min(100%, 480px);
		max-width: none;
		max-height: 80%;
		margin: auto auto 0;
		padding: 8px 0 calc(12px + var(--bottom));
		border: 1px solid var(--line);
		border-width: 1px 0 0;
		border-radius: 20px 20px 0 0;
		background: var(--card);
		color: var(--ink);
		overflow-y: auto;
		animation: rise 0.18s ease-out;
	}
	dialog::backdrop {
		background: #0008;
	}
	@keyframes rise {
		from {
			translate: 0 40px;
			opacity: 0;
		}
	}
	@media (prefers-reduced-motion: reduce) {
		dialog {
			animation: none;
		}
	}
	@media (min-width: 720px) {
		dialog {
			margin: auto;
			border-width: 1px;
			border-radius: 20px;
		}
	}
	fieldset {
		margin: 0;
		padding: 0;
		border: 0;
	}
	legend {
		padding: 12px 24px;
		font-family: Georgia, 'Noto Serif', serif;
		font-size: 21px;
		font-weight: 600;
	}
	label {
		display: flex;
		align-items: center;
		gap: 16px;
		min-height: 52px;
		padding: 8px 24px;
		font-size: 16px;
	}
	label:has(:checked) {
		background: var(--accent-bg);
		color: var(--accent);
		font-weight: 600;
	}
	label:focus-within:has(:focus-visible) {
		outline: 2px solid var(--accent);
		outline-offset: -2px;
	}
	input {
		appearance: none;
		flex: none;
		width: 22px;
		min-height: 22px;
		margin: 0;
		padding: 0;
		border: 2px solid var(--soft);
		border-radius: 50%;
		background: none;
		outline: none;
	}
	input:checked {
		border: 7px solid var(--accent);
	}
</style>
