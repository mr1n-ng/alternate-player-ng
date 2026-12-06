import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import vm from 'node:vm'

const readExtension = (name, encoding) => readFileSync(new URL('../extension/' + name, import.meta.url), encoding)
const player = readExtension('player.js', 'utf8')

test('HLS parser accepts clear fragmented MP4 and excludes unsupported codecs', () => {
    const format = player.slice(player.indexOf('class ОшибкаФорматаHLS'), player.indexOf('const м_Список ='))
    const parser = player.slice(player.indexOf('\tfunction РазобратьСписок('), player.indexOf('\tfunction этотСписокЗаканчиваетсяРекламой('))
    const parse = vm.runInNewContext(format + parser + '\nРазобратьСписок', {
        Проверить: value => assert.ok(value),
        ResolveRelativeUrl: (path, base) => new URL(path, base).href,
        MediaSource: { isTypeSupported: mime => !/hev1|hvc1/.test(mime) },
        м_Журнал: { Вот() {}, Ой() {}, Окак() {}, ФорматироватьЧисло: String },
        м_Статистика: { РазобранСписокСегментов() {} },
        м_i18n: { ФорматироватьЧисло: String },
        м_Twitch: {
            этоРекламныйСегмент: () => false,
            получитьПоддерживаемыеКодеки: () => 'h264',
            сортироватьСписокВариантов: value => value,
        },
        _чИдСессии: 1,
    })
    const base = 'https://video.ttvnw.net/live/media.m3u8'
    const segment = '#EXTINF:4.0,live\nvideo.m4s\n'
    const parseMedia = tags => parse(false, base, '#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:4\n' + tags + segment)
    assert.equal(parseMedia('#EXT-X-MAP:URI="init.mp4"\n').моСегменты[0].сАдресИнициализации,
        'https://video.ttvnw.net/live/init.mp4')
    assert.equal(parseMedia('#EXT-X-KEY:METHOD=NONE\n').моСегменты.length, 1)
    assert.throws(() => parseMedia('#EXT-X-KEY:METHOD=SAMPLE-AES,URI="test.key"\n'), { message: 'J0219' })
    assert.throws(() => parseMedia('#EXT-X-MAP:URI="init.mp4",BYTERANGE="512@0"\n'), { message: 'R0005' })

    const master = `#EXTM3U
#EXT-X-STREAM-INF:BANDWIDTH=5000000,CODECS="hvc1.1.6.L150.90,mp4a.40.2",VIDEO="chunked"
hevc.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=2200000,CODECS="avc1.640028,mp4a.40.2",VIDEO="720p"
avc.m3u8
`
    const {моВарианты: variants} = parse(true, base, master)
    assert.equal(variants.length, 1)
    assert.equal(variants[0].сАбсолютныйАдресСпискаСегментов, 'https://video.ttvnw.net/live/avc.m3u8')
})

test('local diagnostics export includes only the build and media status', () => {
    const start = player.indexOf('const м_Отладка =')
    const closing = '\n})();'
    const source = player.slice(start, player.indexOf(closing, start) + closing.length)
    let contents
    const diagnostics = vm.runInNewContext(source + '\nм_Отладка', {
        ВЕРСИЯ_РАСШИРЕНИЯ: '2026.12.6',
        document: {
            cookie: 'twilight-user=fixture-session',
            getElementById: () => ({ readyState: 2, error: { code: 3, message: 'Fixture detail' } }),
        },
        ЗаписатьТекстВЛокальныйФайл(data) {
            contents = JSON.parse(data)
        },
    })
    diagnostics.СохранитьДиагностику()
    assert.deepEqual(contents, { version: '2026.12.6', failure: null, mediaErrorCode: 3, mediaReadyState: 2 })
})

test('chat toggles the Firefox sidebar and preserves container identity', async () => {
    const source = player.slice(player.indexOf('let используетсяБоковойЧат'), player.indexOf('function ЗаписатьТекстВЛокальныйФайл'))
    const chatUrl = 'https://www.twitch.tv/popout/eslcs/chat?no-mobile-redirect=true'
    const panelChanges = []
    const tabs = []
    const button = {dataset: {}, setAttribute() {}}
    const select = {closest: () => ({}), addEventListener() {}}
    let toggles = 0
    function chatController(storeId) {
        return vm.runInNewContext(source + '\n({НастроитьЧат, ПереключитьЧат})', {
            extensionApi: {sidebarAction: {
                async setPanel({tabId, panel}) {
                    panelChanges.push({tabId, panel})
                },
                async toggle() {
                    toggles++
                },
            }},
            получитьТекущуюВкладку: {чИдВкладки: 5, cХранилищеПеченек: storeId},
            м_Twitch: {ПолучитьАдресПанелиЧата: () => chatUrl},
            ОткрытьАдресВНовойВкладке: url => tabs.push(url),
            Узел: id => id === 'стороначата' ? select : button,
            м_Настройки: {Получить: () => 'right'},
            Текст: String,
        })
    }

    const playerTab = chatController('firefox-default')
    await playerTab.НастроитьЧат()
    playerTab.ПереключитьЧат()
    assert.equal(toggles, 1)
    assert.deepEqual(tabs, [])
    assert.deepEqual(panelChanges, [{tabId: 5, panel: chatUrl}])

    const containerTab = chatController('firefox-container-2')
    await containerTab.НастроитьЧат()
    containerTab.ПереключитьЧат()
    assert.equal(toggles, 1)
    assert.deepEqual(tabs, [chatUrl])
    assert.deepEqual(panelChanges, [{tabId: 5, panel: chatUrl}])
})

test('Chromium docks Twitch chat on either side and leaves unrelated split views alone', async () => {
    const source = player.slice(player.indexOf('let используетсяБоковойЧат'), player.indexOf('function ЗаписатьТекстВЛокальныйФайл'))
    const chatUrl = 'https://www.twitch.tv/popout/eslcs/chat?no-mobile-redirect=true'
    const tab = {id: 5, index: 3, windowId: 7, pinned: false, splitViewId: -1}
    const created = []
    const removed = []
    let peers = []
    let placement = 'right'
    let occupied = false
    const {ПереключитьЧат} = vm.runInNewContext(source + '\n({ПереключитьЧат})', {
        URL,
        extensionApi: {tabs: {
            getCurrent: async () => tab,
            query: async () => peers,
            create: async options => created.push({...options}),
            remove: async id => removed.push(id),
        }},
        получитьТекущуюВкладку: {лРазделениеПоддерживается: true},
        м_Twitch: {ПолучитьАдресПанелиЧата: () => chatUrl},
        м_Настройки: {Получить: () => placement},
        м_Уведомление: {ПоказатьЖопу() { occupied = true }},
        Узел: () => ({}),
        Текст: String,
    })
    await ПереключитьЧат()
    placement = 'left'
    await ПереключитьЧат()
    assert.deepEqual(created.map(({url, splitWithTabId, index}) => [url, splitWithTabId, index]), [
        [chatUrl, tab.id, 4], [chatUrl, tab.id, 3],
    ])
    tab.splitViewId = 12
    peers = [tab, {id: 6, url: 'https://example.invalid/'}]
    await ПереключитьЧат()
    assert.equal(occupied, true)
    assert.deepEqual(removed, [])
    peers = [tab, {id: 6, url: chatUrl}]
    await ПереключитьЧат()
    assert.deepEqual(removed, [6])
})

test('Chromium resolves the cookie store from the player tab ID', async () => {
    const source = player.slice(player.indexOf('async function получитьТекущуюВкладку()'), player.indexOf('const TWITCH_COOKIE_URL'))
    const readTab = vm.runInNewContext(source + '\nполучитьТекущуюВкладку', {
        extensionApi: {
            tabs: {getCurrent: async () => ({id: 12, splitViewId: -1}), createSplit() {}},
            cookies: {getAllCookieStores: async () => [
                {id: 'normal', tabIds: [9]}, {id: 'private', tabIds: [12]},
            ]},
        },
    })
    await readTab()
    assert.equal(readTab.cХранилищеПеченек, 'private')
    assert.equal(readTab.лРазделениеПоддерживается, true)
})

test('background channel lookup returns playback status through a fixed Twitch endpoint', async () => {
    let handler
    let requested
    let encrypted = false
    vm.runInNewContext(readExtension('background.js', 'utf8'), {
        URL, AbortSignal,
        chrome: {runtime: {onMessage: {addListener(listener) { handler = listener }}}},
        async fetch(url, options) {
            requested = {url, credentials: options.credentials, channel: JSON.parse(options.body).variables.login}
            return {ok: true, json: async () => ({data: {user: {stream: {isEncrypted: encrypted}}}})}
        },
    })
    const sender = {frameId: 0, tab: {id: 1}, url: 'https://www.twitch.tv/eslcs'}
    const check = () => new Promise(resolve => {
        assert.equal(handler({type: 'checkChannel', channel: 'eslcs'}, sender, resolve), true)
    })
    assert.equal((await check()).canPlay, true)
    assert.deepEqual(requested, {url: 'https://gql.twitch.tv/gql', credentials: 'omit', channel: 'eslcs'})
    encrypted = true
    assert.equal((await check()).canPlay, false)
})

test('navigating away from a player tab clears its chat only', async () => {
    const changes = []
    let onUpdated
    vm.runInNewContext(readExtension('background.js', 'utf8'), {
        browser: {
            runtime: {onMessage: {addListener() {}}},
            tabs: {onUpdated: {addListener(listener) { onUpdated = listener }}},
            sidebarAction: {
                async getPanel({tabId}) {
                    return tabId === 8 ? 'https://www.twitch.tv/popout/eslcs/chat' : 'moz-extension://example/sidebar.html'
                },
                async setPanel({tabId, panel}) {
                    changes.push({tabId, panel})
                },
            },
        },
    })
    await onUpdated(8, {status: 'complete'})
    await onUpdated(3, {status: 'loading'})
    assert.deepEqual(changes, [])
    await onUpdated(8, {status: 'loading'})
    assert.deepEqual(changes, [{tabId: 8, panel: null}])
})

test('worker remuxes H.264 MPEG-TS and clear H.264 and HEVC fMP4', async () => {
    const directory = mkdtempSync(join(tmpdir(), 'alternate-player-media-'))
    const cases = [
        { name: 'ts', codec: 'libx264', output: /avc1\./ },
        { name: 'avc', init: 'avc-init.mp4', codec: 'libx264', output: /avc1\./ },
        { name: 'hevc', init: 'hevc-init.mp4', codec: 'libx265', output: /(?:hvc1|hev1)\./ },
    ]
    try {
        for (const fixture of cases) {
            generateMedia(directory, fixture)
            const sources = ['0', '1'].map(number =>
                readFileSync(join(directory, fixture.name + number + (fixture.init ? '.m4s' : '.ts'))))
            const header = fixture.init ? readFileSync(join(directory, fixture.init)) : Buffer.alloc(0)
            const remux = await remuxSegments(sources.map(segment => Buffer.concat([header, segment])), fixture.output)
            const result = join(directory, fixture.name + '-remux.mp4')
            writeFileSync(result, Buffer.concat(remux))
            const streams = execFileSync('ffprobe', ['-v', 'error', '-show_entries', 'stream=codec_name',
                '-of', 'csv=p=0', result], {encoding: 'utf8'}).trim().split('\n')
            assert.deepEqual(streams, [fixture.name === 'hevc' ? 'hevc' : 'h264', 'aac'])
        }
    } finally {
        rmSync(directory, {recursive: true, force: true})
    }
})

function generateMedia(directory, { name, init, codec }) {
    const encoding = codec === 'libx265'
        ? ['-x265-params', 'pools=none:frame-threads=1:keyint=30:min-keyint=30:scenecut=0:log-level=error', '-tag:v', 'hvc1']
        : ['-g', '30', '-sc_threshold', '0']
    execFileSync('ffmpeg', ['-hide_banner', '-loglevel', 'error', '-f', 'lavfi', '-i', 'testsrc2=size=160x90:rate=30',
        '-f', 'lavfi', '-i', 'sine=frequency=440:sample_rate=48000', '-t', '2',
        '-c:v', codec, '-preset', 'ultrafast', '-threads', '1', ...encoding, '-c:a', 'aac',
        '-f', 'hls', '-hls_time', '1', '-hls_playlist_type', 'vod',
        ...(init ? ['-hls_segment_type', 'fmp4', '-hls_fmp4_init_filename', init] : []),
        join(directory, name + '.m3u8')])
}

async function remuxSegments(segments, expectedCodec) {
    const wasm = readExtension('wasm.wasm')
    const messages = []
    const log = []
    let receiveResult
    const worker = vm.createContext({
        performance,
        navigator: { userAgent: 'Firefox/160.0' },
        fetch: async name => {
            assert.equal(name, 'wasm.wasm')
            return { arrayBuffer: async () => wasm.buffer.slice(wasm.byteOffset, wasm.byteOffset + wasm.byteLength) }
        },
        postMessage(message) {
            if (message[0] === 2) log.push(...message[2])
            if ([1, 3, 4].includes(message[0])) receiveResult(structuredClone(message))
        },
    })
    vm.runInContext('self = globalThis', worker)
    vm.runInContext(readExtension('worker.js', 'utf8'), worker, {filename: 'worker.js'})
    for (const [index, segment] of segments.entries()) {
        worker.bytes = segment
        worker.sequence = index + 1
        const packet = await new Promise((resolve, reject) => {
            const timeout = setTimeout(() => reject(new Error('worker produced no result')), 4000)
            receiveResult = value => {
                clearTimeout(timeout)
                resolve(value)
            }
            vm.runInContext('onmessage({data: {пДанные: Uint8Array.from(bytes).buffer, чНомер: sequence, лРазрыв: sequence === 1, чДлительность: 1}})', worker)
        })
        assert.equal(packet[0], 1, log.slice(-12).join('\n'))
        const data = packet[1].пДанные
        assert.ok(data.мбМедиасегмент?.length, log.slice(-12).join('\n'))
        if (index === 0) {
            assert.match(data.сКодеки, expectedCodec)
            assert.ok(data.лЕстьВидео && data.лЕстьЗвук)
            messages.push(data.мбСегментИнициализации)
        }
        messages.push(data.мбМедиасегмент)
    }
    return messages
}
