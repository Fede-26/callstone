import { redirect } from '@sveltejs/kit';
import { resolve } from '$app/paths';
import { app } from '#lib/app.svelte.ts';
import { speak } from '#lib/i18n.ts';
import type { LayoutLoad } from './$types';

// The app runs only on the phone: there is no server to render pages.
export const ssr = false;

let loaded = false;

export const load: LayoutLoad = async ({ url }) => {
	const first = !loaded;
	if (first) {
		await app.load();
		speak(app.settings.language);
		loaded = true;
	}
	const { latitude, start } = app.settings;
	if (latitude === undefined) {
		// First run: nothing works until there is an area to listen to.
		if (!['/welcome', '/area', '/licenses'].some((path) => url.pathname === path)) {
			redirect(307, resolve('/welcome'));
		}
	} else if (first && url.pathname === '/' && start === 'stations') {
		redirect(307, resolve('/stations'));
	}
};
