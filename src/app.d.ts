// See https://svelte.dev/docs/kit/types#app.d.ts
declare global {
	namespace App {
		interface PageState {
			/** The list of choices on the screen: see Select.svelte. */
			choosing?: string;
		}
	}
}

export {};
