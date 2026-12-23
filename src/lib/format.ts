import { app } from './app.svelte.ts';
import { locale, t } from './i18n.ts';

const number = (value: number, digits = 0) =>
	value.toLocaleString(locale, { minimumFractionDigits: digits, maximumFractionDigits: digits });

/** How long ago, in one unit: a second more or less does not matter on the air. */
export function age(time: number, now = app.now): string {
	const minutes = Math.floor((now - time) / 60_000);
	if (minutes < 1) return t('age.now');
	if (minutes < 60) return t('age.minutes', { n: minutes });
	if (minutes < 48 * 60) return t('age.hours', { n: Math.floor(minutes / 60) });
	return t('age.days', { n: Math.floor(minutes / 1440) });
}

/** Of the day, as the phone writes it. */
export const clock = (time: number) =>
	new Date(time).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });

/** "today", "yesterday", then the date. */
export function day(time: number, now = app.now): string {
	const start = (t: number) => new Date(t).setHours(0, 0, 0, 0);
	// Rounded: with daylight saving time a day can have 23 or 25 hours.
	const days = Math.round((start(now) - start(time)) / 86_400_000);
	if (days < 2)
		return new Intl.RelativeTimeFormat(locale, { numeric: 'auto' }).format(-days, 'day');
	return new Date(time).toLocaleDateString(locale, {
		weekday: 'long',
		day: 'numeric',
		month: 'long'
	});
}

export function distance(km: number, units = app.settings.units): string {
	const value = units === 'imperial' ? km / 1.609344 : km;
	return `${number(value, value < 10 ? 1 : 0)} ${units === 'imperial' ? 'mi' : 'km'}`;
}

export function speed(kmh: number, units = app.settings.units): string {
	return units === 'imperial' ? `${number(kmh / 1.609344)} mph` : `${number(kmh)} km/h`;
}

export function altitude(m: number, units = app.settings.units): string {
	return units === 'imperial' ? `${number(m / 0.3048)} ft` : `${number(m)} m`;
}

export function coordinates(
	latitude: number,
	longitude: number,
	format = app.settings.coordinates
): string {
	if (format === 'locator') return locator(latitude, longitude);
	if (format === 'plus') return plusCode(latitude, longitude);
	if (format === 'decimal') return `${latitude.toFixed(5)}, ${longitude.toFixed(5)}`;
	const part = (value: number, letters: string, width: number) => {
		// In hundredths of a minute, so that 59.999 becomes a whole degree.
		const total = Math.round(Math.abs(value) * 6000);
		const minutes = ((total % 6000) / 100).toFixed(2).padStart(5, '0');
		return `${String(Math.floor(total / 6000)).padStart(width, '0')}°${minutes}'${letters[value < 0 ? 1 : 0]}`;
	};
	return `${part(latitude, 'NS', 2)} ${part(longitude, 'EW', 3)}`;
}

/** Maidenhead locator, six characters. */
export function locator(latitude: number, longitude: number): string {
	const x = Math.min(longitude + 180, 359.99999);
	const y = Math.min(latitude + 90, 179.99999);
	const letter = (n: number, first: string) => String.fromCharCode(first.charCodeAt(0) + n);
	return (
		letter(Math.floor(x / 20), 'A') +
		letter(Math.floor(y / 10), 'A') +
		Math.floor((x % 20) / 2) +
		Math.floor(y % 10) +
		letter(Math.floor((x % 2) * 12), 'a') +
		letter(Math.floor((y % 1) * 24), 'a')
	);
}

const rad = Math.PI / 180;
type Point = { latitude: number; longitude: number };

/** Kilometres on a sphere, and degrees from north. */
export function between(a: Point, b: Point): { km: number; bearing: number } {
	const [y1, y2] = [a.latitude * rad, b.latitude * rad];
	const dx = (b.longitude - a.longitude) * rad;
	const h = Math.sin((y2 - y1) / 2) ** 2 + Math.cos(y1) * Math.cos(y2) * Math.sin(dx / 2) ** 2;
	const bearing = Math.atan2(
		Math.sin(dx) * Math.cos(y2),
		Math.cos(y1) * Math.sin(y2) - Math.sin(y1) * Math.cos(y2) * Math.cos(dx)
	);
	return { km: 12742 * Math.asin(Math.sqrt(h)), bearing: (bearing / rad + 360) % 360 };
}

export const compass = (degrees: number) => t('compass').split(' ')[Math.round(degrees / 45) % 8];

/** "12 km NE", from the centre of the area. */
export function fromCentre(point: Point): { km: number; text: string } | undefined {
	const { latitude, longitude } = app.settings;
	if (latitude === undefined || longitude === undefined) return;
	const { km, bearing } = between({ latitude, longitude }, point);
	return { km, text: `${distance(km)} ${compass(bearing)}` };
}

/** A full Plus Code of 10 digits, about 14 metres wide: see github.com/google/open-location-code. */
export function plusCode(latitude: number, longitude: number): string {
	const digits = '23456789CFGHJMPQRVWX';
	// In cells of 1/8000 of a degree. Rounding first keeps a point on the edge of a cell inside it.
	const cells = (degrees: number) => Math.floor(Math.round(degrees * 8e8) / 1e5);
	// The north pole belongs to the last row.
	let y = Math.min(cells(latitude) + 90 * 8000, 180 * 8000 - 1);
	let x = (cells(longitude) + 3 * 180 * 8000) % (360 * 8000);
	let code = '';
	for (let pair = 0; pair < 5; pair++) {
		code = digits[y % 20] + digits[x % 20] + code;
		y = Math.floor(y / 20);
		x = Math.floor(x / 20);
	}
	return `${code.slice(0, 8)}+${code.slice(8)}`;
}
