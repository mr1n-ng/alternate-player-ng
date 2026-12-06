'use strict';

const channelName = /^[a-z0-9_]{1,25}$/i;
const twitchOrigins = new Set(['https://www.twitch.tv', 'https://m.twitch.tv']);

const extensionApi = globalThis.browser ?? globalThis.chrome;

async function checkChannel(channel) {
	try {
		const response = await fetch('https://gql.twitch.tv/gql', {
			method: 'POST',
			credentials: 'omit',
			redirect: 'error',
			signal: AbortSignal.timeout(15000),
			headers: {
				'Client-ID': 'kimne78kx3ncx6brgo4mv6wki5h1ko',
				'Content-Type': 'text/plain; charset=UTF-8'
			},
			body: JSON.stringify({
				query: 'query($login: String!) { user(login: $login) { stream { isEncrypted } watchParty { session { state } } } }',
				variables: {login: channel}
			})
		});
		if (response.ok) {
			const {data} = await response.json();
			const user = data?.user;
			return {canPlay: !!user?.stream && user.stream.isEncrypted !== true &&
				user.watchParty?.session?.state !== 'IN_PROGRESS'};
		}
	} catch (_) {}
	return null;
}

extensionApi.runtime.onMessage.addListener((message, sender, respond) => {
	if (!['openPlayer', 'checkChannel'].includes(message?.type) ||
		typeof message.channel !== 'string' || !channelName.test(message.channel) ||
		sender.frameId !== 0 || !Number.isInteger(sender.tab?.id) ||
		typeof sender.url !== 'string' || !twitchOrigins.has(new URL(sender.url).origin)) {
		return;
	}
	if (message.type === 'checkChannel') {
		checkChannel(message.channel).then(respond);
	} else {
		const player = new URL(extensionApi.runtime.getURL('player.html'));
		player.searchParams.set('channel', message.channel.toLowerCase());
		const update = {url: player.href};
		if (extensionApi.runtime.getBrowserInfo && message.replace === true) {
			update.loadReplace = true;
		}
		extensionApi.tabs.update(sender.tab.id, update).then(() => respond(true), () => respond(false));
	}
	return true;
});

// Firefox keeps a tab-specific panel after the tab navigates. Clear our chat on the next page load.
if (extensionApi.sidebarAction) {
	extensionApi.tabs.onUpdated.addListener(async (tabId, {status}) => {
		if (status !== 'loading') {
			return;
		}
		try {
			const panel = await extensionApi.sidebarAction.getPanel({tabId});
			if (panel?.startsWith('https://www.twitch.tv/popout/')) {
				await extensionApi.sidebarAction.setPanel({tabId, panel: null});
			}
		} catch (_) {
			// The tab can close while the sidebar APIs are resolving.
		}
	}, {properties: ['status']});
}
