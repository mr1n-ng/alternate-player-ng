'use strict';

const channelName = /^[a-z0-9_]{1,25}$/i;
const twitchOrigins = new Set(['https://www.twitch.tv', 'https://m.twitch.tv']);

browser.runtime.onMessage.addListener((message, sender) => {
	if (message?.type !== 'openPlayer' || typeof message.channel !== 'string' ||
		!channelName.test(message.channel) || sender.frameId !== 0 || !Number.isInteger(sender.tab?.id) ||
		typeof sender.url !== 'string' || !twitchOrigins.has(new URL(sender.url).origin)) {
		return;
	}
	const player = new URL(browser.runtime.getURL('player.html'));
	player.searchParams.set('channel', message.channel.toLowerCase());
	return browser.tabs.update(sender.tab.id, {url: player.href, loadReplace: message.replace === true});
});

// Firefox keeps a tab-specific panel after the tab navigates. Clear our chat on the next page load.
if (browser.sidebarAction) {
	browser.tabs.onUpdated.addListener(async (tabId, {status}) => {
		if (status !== 'loading') {
			return;
		}
		try {
			const panel = await browser.sidebarAction.getPanel({tabId});
			if (panel?.startsWith('https://www.twitch.tv/popout/')) {
				await browser.sidebarAction.setPanel({tabId, panel: null});
			}
		} catch (_) {
			// The tab can close while the sidebar APIs are resolving.
		}
	}, {properties: ['status']});
}
