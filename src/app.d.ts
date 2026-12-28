// See https://svelte.dev/docs/kit/types#app.d.ts
declare global {
	namespace App {
		interface PageState {
			/** The list of choices on the screen: see Select.svelte. */
			choosing?: string;
			/** A question is on the screen: see Confirm.svelte. */
			asking?: boolean;
			/** The TNCs on Bluetooth are on the screen: see Tncs.svelte. */
			searching?: boolean;
		}
	}
}

export {};
