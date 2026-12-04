/* 网播服务前端：只做界面与播放器选型，解析/解密/请求头全部由手机端负责。 */
(function () {
    'use strict';

    var TOKEN = new URLSearchParams(location.search).get('k') || '';
    var API = '/webplayer/api';
    var STREAM = '/webplayer/stream';

    var state = { sites: [], site: '', page: 1, tid: '', mode: 'list', keyword: '', hls: null, lastList: [] };

    var el = {
        siteSelect: document.getElementById('siteSelect'),
        searchForm: document.getElementById('searchForm'),
        searchInput: document.getElementById('searchInput'),
        cats: document.getElementById('cats'),
        grid: document.getElementById('grid'),
        pager: document.getElementById('pager'),
        pageInfo: document.getElementById('pageInfo'),
        prevPage: document.getElementById('prevPage'),
        nextPage: document.getElementById('nextPage'),
        detail: document.getElementById('detail'),
        player: document.getElementById('player'),
        video: document.getElementById('video'),
        playerTip: document.getElementById('playerTip'),
        playerTitle: document.getElementById('playerTitle'),
        episodes: document.getElementById('episodes'),
        banner: document.getElementById('banner'),
        loading: document.getElementById('loading'),
        btnHome: document.getElementById('btnHome'),
        btnBack: document.getElementById('btnBack')
    };

    function log() {
        try { console.log.apply(console, ['[webplayer]'].concat([].slice.call(arguments))); } catch (e) { }
    }

    function showBanner(text, sticky) {
        el.banner.textContent = text || '';
        el.banner.hidden = !text;
        if (text && !sticky) setTimeout(function () { if (el.banner.textContent === text) el.banner.hidden = true; }, 6000);
    }

    function busy(on) {
        el.loading.hidden = !on;
    }

    function withToken(url) {
        if (!TOKEN) return url;
        return url + (url.indexOf('?') >= 0 ? '&' : '?') + 'k=' + encodeURIComponent(TOKEN);
    }

    function api(params) {
        var query = Object.keys(params).map(function (key) {
            var value = params[key];
            if (value === undefined || value === null || value === '') return '';
            return encodeURIComponent(key) + '=' + encodeURIComponent(value);
        }).filter(Boolean).join('&');
        var url = withToken(API + (query ? '?' + query : ''));
        log('api', query);
        return fetch(url, { credentials: 'same-origin' }).then(function (res) {
            if (res.status === 401) throw new Error('令牌无效，请在手机端重新复制链接');
            return res.text().then(function (text) {
                var data;
                try { data = JSON.parse(text); } catch (e) { throw new Error('服务返回了非 JSON 内容'); }
                if (data && data.error) throw new Error(data.error);
                return data;
            });
        });
    }

    /** 媒体流地址：u=目标地址，h=请求头 JSON；两者都要 encodeURIComponent（手机端按 URL 解码）。 */
    function streamUrl(target, headers) {
        var url = STREAM + '?u=' + encodeURIComponent(target);
        if (headers && Object.keys(headers).length) url += '&h=' + encodeURIComponent(JSON.stringify(headers));
        return withToken(url);
    }

    /** CENC clearkey 源：由手机端按样本解密后再给浏览器，浏览器只负责解码显示。 */
    function cencUrl(target, headers, key) {
        var url = '/webplayer/cenc?u=' + encodeURIComponent(target) + '&key=' + encodeURIComponent(key);
        if (headers && Object.keys(headers).length) url += '&h=' + encodeURIComponent(JSON.stringify(headers));
        return withToken(url);
    }

    function loadConfig() {
        busy(true);
        return api({ ac: 'config' }).then(function (data) {
            state.sites = (data.sites || []).filter(function (site) { return site && site.key; });
            if (!state.sites.length) throw new Error('当前没有可用的站点配置');
            var saved = localStorage.getItem('webplayer.site');
            var site = state.sites.filter(function (item) { return item.key === saved; })[0] || state.sites[0];
            state.site = site.key;
            el.siteSelect.innerHTML = '';
            state.sites.forEach(function (item) {
                var option = document.createElement('option');
                option.value = item.key;
                option.textContent = item.name || item.key;
                option.selected = item.key === state.site;
                el.siteSelect.appendChild(option);
            });
            log('sites', state.sites.length, 'current', state.site);
        }).finally(function () { busy(false); });
    }

    function loadList(reset) {
        if (reset) state.page = 1;
        busy(true);
        return api({ key: state.site, t: state.tid, pg: state.page }).then(function (data) {
            renderCats(data.class || []);
            renderGrid(data.list || []);
            var hasNext = (data.list || []).length > 0;
            el.pager.hidden = state.mode !== 'list';
            el.pageInfo.textContent = '第 ' + state.page + ' 页';
            el.nextPage.disabled = !hasNext;
            el.prevPage.disabled = state.page <= 1;
        }).catch(function (e) {
            showBanner(e.message || '加载失败');
            renderGrid([]);
        }).finally(function () { busy(false); });
    }

    function renderCats(cats) {
        el.cats.innerHTML = '';
        if (state.mode !== 'list' || !cats.length) { el.cats.hidden = true; return; }
        el.cats.hidden = false;
        var all = document.createElement('button');
        all.className = 'chip' + (state.tid ? '' : ' on');
        all.textContent = '全部';
        all.onclick = function () { state.tid = ''; loadList(true); };
        el.cats.appendChild(all);
        cats.forEach(function (cat) {
            var button = document.createElement('button');
            button.className = 'chip' + (state.tid === String(cat.type_id) ? ' on' : '');
            button.textContent = cat.type_name || cat.type_id;
            button.onclick = function () { state.tid = String(cat.type_id); loadList(true); };
            el.cats.appendChild(button);
        });
    }

    function renderGrid(list) {
        state.lastList = list;
        el.grid.innerHTML = '';
        el.detail.hidden = true;
        el.grid.hidden = false;
        if (!list.length) {
            el.grid.innerHTML = '<p class="empty">没有内容</p>';
            return;
        }
        list.forEach(function (item) {
            var card = document.createElement('div');
            card.className = 'card';
            var img = document.createElement('img');
            img.loading = 'lazy';
            img.alt = item.vod_name || '';
            img.src = item.vod_pic ? withToken(item.vod_pic) : '';
            img.onerror = function () { img.style.visibility = 'hidden'; };
            var title = document.createElement('div');
            title.className = 'card-title';
            title.textContent = item.vod_name || '未命名';
            var remark = document.createElement('div');
            remark.className = 'card-remark';
            remark.textContent = item.vod_remarks || '';
            card.appendChild(img);
            card.appendChild(title);
            card.appendChild(remark);
            card.onclick = function () { openDetail(item.vod_id); };
            el.grid.appendChild(card);
        });
    }

    function parseEpisodes(item) {
        var from = (item.vod_play_from || '').split('$$$');
        var urls = (item.vod_play_url || '').split('$$$');
        var groups = [];
        for (var i = 0; i < urls.length; i++) {
            var raw = urls[i];
            if (!raw) continue;
            var episodes = raw.split('#').map(function (seg) {
                var cut = seg.indexOf('$');
                if (cut < 0) return { name: '播放', url: seg };
                return { name: seg.substring(0, cut), url: seg.substring(cut + 1) };
            }).filter(function (ep) { return ep.url; });
            if (episodes.length) groups.push({ flag: from[i] || ('线路' + (i + 1)), episodes: episodes });
        }
        return groups;
    }

    function openDetail(id) {
        if (!id) return;
        busy(true);
        api({ key: state.site, ids: id }).then(function (data) {
            var item = (data.list || [])[0];
            if (!item) throw new Error('详情为空');
            renderDetail(item);
        }).catch(function (e) {
            showBanner(e.message || '详情加载失败');
        }).finally(function () { busy(false); });
    }

    function renderDetail(item) {
        el.grid.hidden = true;
        el.pager.hidden = true;
        el.cats.hidden = true;
        el.detail.hidden = false;
        el.detail.innerHTML = '';

        var head = document.createElement('div');
        head.className = 'detail-head';
        if (item.vod_pic) {
            var img = document.createElement('img');
            img.src = withToken(item.vod_pic);
            head.appendChild(img);
        }
        var info = document.createElement('div');
        var name = document.createElement('h2');
        name.textContent = item.vod_name || '';
        info.appendChild(name);
        [item.vod_year, item.vod_area, item.type_name].filter(Boolean).forEach(function (text) {
            var span = document.createElement('span');
            span.className = 'tag';
            span.textContent = text;
            info.appendChild(span);
        });
        var content = document.createElement('p');
        content.className = 'detail-content';
        content.textContent = item.vod_content || item.vod_remarks || '';
        info.appendChild(content);
        head.appendChild(info);
        el.detail.appendChild(head);

        var groups = parseEpisodes(item);
        if (!groups.length) {
            var tip = document.createElement('p');
            tip.className = 'empty';
            tip.textContent = '该片没有可播放的剧集地址';
            el.detail.appendChild(tip);
            return;
        }
        groups.forEach(function (group, groupIndex) {
            var row = document.createElement('div');
            row.className = 'ep-row';
            var label = document.createElement('span');
            label.className = 'ep-flag';
            label.textContent = group.flag;
            row.appendChild(label);
            group.episodes.forEach(function (ep, index) {
                var button = document.createElement('button');
                button.className = 'chip';
                button.textContent = ep.name;
                button.onclick = function () {
                    play(group, index);
                };
                row.appendChild(button);
            });
            el.detail.appendChild(row);
        });
        log('detail', item.vod_id, 'groups', groups.length);
    }

    function play(group, index) {
        var ep = group.episodes[index];
        busy(true);
        api({ key: state.site, flag: group.flag, id: ep.url }).then(function (data) {
            var target = data.url || (Array.isArray(data.urls) && data.urls[0]) || '';
            if (!target) throw new Error('站源没有返回播放地址');
            if (data.drm && !data.drm.key) {
                // 兜底：只有 DRM 标记、没有可用密钥时明确提示换线路，而不是黑屏。
                tip('该线路是加密源，但站源没有给出密钥，网页端无法解密；请换一条线路。');
                return;
            }
            if (Number(data.parse) === 1 && !looksLikeMedia(target)) {
                tip('该线路需要站点解析（嗅探），网页端暂不支持；请换一条直链线路。');
                return;
            }
            openPlayer(ep.name, target, data.header || {}, group, index, data.drm);
        }).catch(function (e) {
            tip(e.message || '播放失败');
        }).finally(function () { busy(false); });
    }

    function looksLikeMedia(url) {
        var lower = (url || '').toLowerCase();
        return lower.indexOf('.m3u8') >= 0 || lower.indexOf('.mp4') >= 0 || lower.indexOf('.flv') >= 0 || lower.indexOf('/proxy') >= 0;
    }

    function tip(text) {
        el.player.hidden = false;
        el.playerTip.hidden = false;
        el.playerTip.textContent = text;
        el.video.style.display = 'none';
        showBanner(text, true);
    }

    function destroyPlayer() {
        if (state.hls) {
            try { state.hls.destroy(); } catch (e) { }
            state.hls = null;
        }
        el.video.pause();
        el.video.removeAttribute('src');
        el.video.load();
    }

    function openPlayer(title, target, headers, group, index, drm) {
        el.player.hidden = false;
        el.playerTip.hidden = true;
        el.video.style.display = '';
        el.playerTitle.textContent = title || '';
        renderPlayerEpisodes(group, index);
        loadVideo(target, headers, drm);
    }

    function renderPlayerEpisodes(group, index) {
        el.episodes.innerHTML = '';
        group.episodes.forEach(function (ep, i) {
            var button = document.createElement('button');
            button.className = 'chip' + (i === index ? ' on' : '');
            button.textContent = ep.name;
            button.onclick = function () {
                // 切集：走同一套接口拿新地址，播放器实例能复用就复用（同格式不重建）。
                play(group, i);
            };
            el.episodes.appendChild(button);
        });
    }

    function loadVideo(target, headers, drm) {
        var encrypted = !!(drm && drm.key);
        var url = encrypted ? cencUrl(target, headers, drm.key) : streamUrl(target, headers);
        if (encrypted) log('cenc', 'key=' + String(drm.key).substring(0, 24) + '…');
        destroyPlayer();
        var lower = (target || '').toLowerCase();
        var isHls = lower.indexOf('.m3u8') >= 0 || lower.indexOf('m3u8') >= 0;
        if (isHls && window.Hls && window.Hls.isSupported()) {
            var hls = new window.Hls({ enableWorker: true, maxBufferLength: 30 });
            hls.on(window.Hls.Events.ERROR, function (event, data) {
                if (!data || !data.fatal) return;
                log('hls error', data.type, data.details);
                tip('HLS 播放失败（' + (data.details || data.type) + '），请换一条线路。');
            });
            hls.loadSource(url);
            hls.attachMedia(el.video);
            hls.on(window.Hls.Events.MANIFEST_PARSED, function () {
                el.video.play().catch(function () { });
            });
            state.hls = hls;
            return;
        }
        // Safari/移动端走原生 HLS；能力探测失败时给出明确提示，避免只看到一个黑屏。
        var probe = el.video.canPlayType('application/vnd.apple.mpegurl');
        if (isHls && !probe && !(window.Hls && window.Hls.isSupported())) {
            tip('当前浏览器不支持 HLS（缺少 hls.js 且原生不支持），请换浏览器。');
            return;
        }
        el.video.src = url;
        el.video.play().catch(function () { });
        el.video.onerror = function () {
            tip('浏览器无法解码该视频（可能是 HEVC/加密源），请换一条线路。');
        };
    }

    el.siteSelect.onchange = function () {
        state.site = el.siteSelect.value;
        localStorage.setItem('webplayer.site', state.site);
        state.tid = '';
        state.mode = 'list';
        state.keyword = '';
        el.searchInput.value = '';
        loadList(true);
    };

    el.searchForm.onsubmit = function (event) {
        event.preventDefault();
        var word = el.searchInput.value.trim();
        if (!word) { state.mode = 'list'; return loadList(true); }
        state.mode = 'search';
        state.keyword = word;
        busy(true);
        api({ key: state.site, wd: word, quick: 1, pg: 1 }).then(function (data) {
            el.cats.hidden = true;
            el.pager.hidden = true;
            renderGrid(data.list || []);
        }).catch(function (e) {
            showBanner(e.message || '搜索失败');
        }).finally(function () { busy(false); });
    };

    el.btnHome.onclick = function () {
        state.mode = 'list';
        state.tid = '';
        state.page = 1;
        el.searchInput.value = '';
        el.player.hidden = true;
        destroyPlayer();
        loadList(true);
    };

    el.btnBack.onclick = function () {
        el.player.hidden = true;
        destroyPlayer();
    };

    el.prevPage.onclick = function () { if (state.page > 1) { state.page--; loadList(false); } };
    el.nextPage.onclick = function () { state.page++; loadList(false); };

    window.addEventListener('error', function (event) {
        log('window error', event.message);
    });
    window.addEventListener('unhandledrejection', function (event) {
        log('unhandled rejection', event.reason && event.reason.message);
    });

    loadConfig().then(function () { return loadList(true); }).catch(function (e) {
        showBanner(e.message || '连接手机端失败', true);
        log('boot failed', e && e.message);
    });
})();
