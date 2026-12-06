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
