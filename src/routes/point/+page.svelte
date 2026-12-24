<script lang="ts">
	import { resolve } from '$app/paths';
	import { goto, pushState } from '$app/navigation';
	import { page } from '$app/state';
	import type { Map } from 'maplibre-gl';
	import { app } from '#lib/app.svelte.ts';
	import { engine } from '#lib/engine.ts';
	import { age } from '#lib/format.ts';
	import Header from '#lib/Header.svelte';
	import Icon from '#lib/Icon.svelte';
	import { t } from '#lib/i18n.ts';
	import { areaView, createMap, type View } from '#lib/map.ts';
	import Mark from '#lib/Mark.svelte';
	import { clash, commentMax, nameOk } from '#lib/points.ts';
	import Select from '#lib/Select.svelte';
	import SymbolList from '#lib/SymbolList.svelte';
	import { describe } from '#lib/symbols.ts';

	const hour = 3_600_000;
	const times = [1, 2, 6, 12, 24].map((n) => ({
		value: n,
		label: t(n === 1 ? 'points.hour' : 'points.hours', { n })
	}));

	/** The point to change: one of the user, or of a station that no longer cares for it. */
	const old = page.url.searchParams.get('name') ?? '';
	const before = app.points.get(old) ?? app.stations.get(old)?.position;

	let name = $state(old);
	let comment = $state(before?.comment ?? '');
	let symbol = $state(before?.symbol ?? '\\/');
	let hours = $state(2);
	/** The name that the user agreed to take from another station. */
	let agreed = $state('');
	let wrong = $state(false);

	const id = $derived(name.trim());
	const bytes = $derived(new TextEncoder().encode(comment.trim()).length);
	const taken = $derived(clash(id, app.settings.callsign, app.stations, app.points));
	const ready = $derived(
		nameOk(id) &&
			bytes <= commentMax &&
			taken?.kind !== 'station' &&
			(taken?.kind !== 'object' || agreed === id)
	);

	/** Where the point is, or where the main map was if the user comes from there. */
	const number = (key: string) => Number(page.url.searchParams.get(key) || NaN);
	const asked = [number('longitude'), number('latitude'), number('zoom')];
	const start: View = before
		? { center: [before.longitude, before.latitude], zoom: 15 }
		: asked.every(Number.isFinite)
			? { center: [asked[0], asked[1]], zoom: asked[2] }
			: areaView();
	let map = $state.raw<Map>();

	function open(container: HTMLElement) {
		let closed = false;
		createMap(container, start).then((ready) => {
			if (!ready || closed) return ready?.remove();
			map = ready;
		});
		return () => {
			closed = true;
			map?.remove();
			map = undefined;
		};
	}

	const choosing = $derived(page.state.choosing === 'symbol');
	function pick(next: string) {
		symbol = next;
		history.back();
	}

	async function add(event: SubmitEvent) {
		event.preventDefault();
		if (!map || !ready) return;
		const { lng, lat } = map.getCenter().wrap();
		try {
			await engine.mark({
				name: id,
				latitude: Number(lat.toFixed(5)),
				longitude: Number(lng.toFixed(5)),
				symbol,
				comment: comment.trim(),
				time: hours * hour
			});
			await app.update();
			// The list says whether it left. Going back leads to where the user was.
			await goto(resolve('/points'), { replaceState: true });
		} catch {
			wrong = true;
		}
	}
</script>

<!-- Hidden and not removed, so that the map and the form stay as they are. -->
<div hidden={choosing}>
	<Header title={old || t('points.new')} back />
	{#if !old}<p class="soft intro">{t('points.intro')}</p>{/if}

	{#if app.missing}
		<section class="part">
			<p>{t(`beacon.missing.${app.missing}`)}</p>
			<a class="button" href={resolve('/settings')}>{t('settings.title')}</a>
		</section>
	{:else}
		<form class="part" onsubmit={add}>
			{#if !old}
				<div class="item">
					<Icon name="tag" />
					<label for="name">{t('points.name')}<small>{t('points.name.hint')}</small></label>
					<input
						id="name"
						bind:value={name}
						maxlength="9"
						size="10"
						autocapitalize="characters"
						autocomplete="off"
						aria-invalid={id !== '' && !nameOk(id)}
						aria-describedby="clash"
					/>
				</div>
			{/if}
			<div id="clash" aria-live="polite">
				{#if id && !nameOk(id)}
					<p class="bad">{t('points.name.wrong')}</p>
				{:else if taken?.kind === 'station'}
					<p class="bad">{t('points.clash.station')}</p>
				{:else if taken?.kind === 'mine' && id !== old}
					<p class="soft">{t('points.clash.mine')}</p>
				{:else if taken?.kind === 'object'}
					<p class="bad">
						{t('points.clash.object', { callsign: taken.sender, age: age(taken.heard) })}
					</p>
					<label class="item">
						<Icon name="flag" />
						<span>{t('points.clash.agree')}</span>
						<input
							type="checkbox"
							role="switch"
							checked={agreed === id}
							onchange={(event) => (agreed = event.currentTarget.checked ? id : '')}
						/>
					</label>
				{/if}
			</div>
			<button type="button" class="item" onclick={() => pushState('', { choosing: 'symbol' })}>
				<Mark {symbol} />
				<span>{t('points.symbol')}<small>{describe(symbol).name}</small></span>
				<Icon name="chevron-right" />
			</button>
			<div class="item">
				<Icon name="clock" />
				<label for="hours">{t('points.time')}<small>{t('points.time.hint')}</small></label>
				<Select
					id="hours"
					title={t('points.time')}
					value={hours}
					options={times}
					onselect={(value) => (hours = value)}
				/>
			</div>
			<div class="comment">
				<label for="comment">{t('station.comment')}</label>
				<input
					id="comment"
					bind:value={comment}
					maxlength={commentMax}
					autocomplete="off"
					aria-invalid={bytes > commentMax}
				/>
				{#if bytes > commentMax}<p class="bad" role="alert">{t('points.comment.long')}</p>{/if}
			</div>
			<p class="soft">{t('beacon.place.exact')}</p>
			<div class="frame">
				<div class="map" {@attach open}></div>
				<div class="cross" aria-hidden="true"></div>
			</div>
			<button class="primary" disabled={!ready || !map}>
				{t(old ? 'points.save' : 'points.add')}
			</button>
			<div role="status">
				{#if wrong}<p class="bad">{t('points.wrong')}</p>{/if}
				{#if !app.sends}<p class="soft">{t('beacon.state.offline')}</p>{/if}
			</div>
		</form>
	{/if}
</div>
{#if choosing}
	<Header title={t('points.symbol')} back />
	<SymbolList value={symbol} onpick={pick} />
{/if}

<style>
	.intro,
	#clash p,
	.frame {
		margin-bottom: 8px;
	}
	.comment {
		display: grid;
		margin-bottom: 12px;
	}
	.primary {
		margin: 8px 0;
	}
	.frame {
		position: relative;
		height: 260px;
		overflow: hidden;
		border: 1px solid var(--line);
		border-radius: 14px;
	}
	.map {
		position: absolute;
		inset: 0;
	}
	.cross {
		position: absolute;
		inset: 0;
		margin: auto;
		width: 14px;
		height: 14px;
		border: 3px solid #fff;
		border-radius: 50%;
		background: #c2542d;
		pointer-events: none;
	}
</style>
