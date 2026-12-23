import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
	// Permanent: Android treats another id as another app.
	appId: 'top.zotti.callstone',
	appName: 'Callstone',
	webDir: 'build',
	plugins: {
		SystemBars: { insetsHandling: 'css', initialViewportFitValueHint: 'cover' }
	}
};

export default config;
