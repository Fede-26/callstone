import { pushState } from '$app/navigation';

/** What Confirm.svelte asks. [yes] is the text of the button that goes on. */
export type Question = { text: string; yes: string; answer: boolean };

let current = $state.raw<Question>();
export const question = () => current;

/** Asks before something that cannot be undone. The back button of the phone means no. */
export function ask(text: string, yes: string): Promise<boolean> {
	const asked: Question = { text, yes, answer: false };
	current = asked;
	pushState('', { asking: true });
	// The history changes later: whoever goes to another page after the answer must wait for it.
	return new Promise((resolve) =>
		addEventListener('popstate', () => resolve(asked.answer), { once: true })
	);
}
