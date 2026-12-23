import { registerPlugin } from '@capacitor/core';

export type EngineStatus = { state: 'idle'; version: string };

/** The Kotlin side of the app: see EnginePlugin.kt. */
export interface Engine {
	status(): Promise<EngineStatus>;
}

export const engine = registerPlugin<Engine>('Engine', {
	// In a desktop browser, used only for development, there is no Kotlin engine.
	web: { status: async () => ({ state: 'idle', version: 'dev' }) }
});
