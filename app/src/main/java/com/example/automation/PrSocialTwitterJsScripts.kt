package com.example.automation

object PrSocialTwitterJsScripts {

    private const val VISIBILITY_HELPER_JS = """
        function isElVisible(el) {
            if (!el) return false;
            var r = el.getBoundingClientRect();
            if (r.width <= 0 || r.height <= 0) return false;
            try {
                var st = window.getComputedStyle(el);
                if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity) === 0) return false;
            } catch (e) {}
            return true;
        }
    """

    private const val TWITTER_STRIP_HELPER_JS = """
        function parseRgbSample(raw) {
            if (!raw) return null;
            var m = raw.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)/i);
            if (!m) return null;
            var a = m[4] !== undefined ? parseFloat(m[4]) : 1;
            if (a < 0.25) return null;
            return {
                r: parseInt(m[1], 10),
                g: parseInt(m[2], 10),
                b: parseInt(m[3], 10)
            };
        }

        function isDarkCardSurface(el) {
            if (!el) return false;
            var cls = (el.className && typeof el.className === 'string') ? el.className.toLowerCase() : '';
            if (el.getAttribute('aria-selected') === 'true' || el.getAttribute('aria-pressed') === 'true') return true;
            if (cls.indexOf('bg-black') !== -1 || cls.indexOf('bg-gray-900') !== -1 || cls.indexOf('bg-neutral-900') !== -1) {
                return true;
            }
            try {
                var bg = window.getComputedStyle(el).backgroundColor || '';
                var c = parseRgbSample(bg);
                if (c && ((c.r + c.g + c.b) / 3) < 85) return true;
            } catch (e) {}
            return false;
        }

        function hasDarkIconBox(el) {
            var nodes = [el];
            var children = el.querySelectorAll('div, span, figure, picture, svg');
            for (var i = 0; i < children.length && i < 20; i++) {
                nodes.push(children[i]);
            }
            for (var j = 0; j < nodes.length; j++) {
                var n = nodes[j];
                var nr = n.getBoundingClientRect();
                if (nr.width < 18 || nr.height < 18 || nr.width > 74 || nr.height > 74) continue;
                try {
                    var st = window.getComputedStyle(n);
                    var c = parseRgbSample(st.backgroundColor || '');
                    if (c && Math.max(c.r, c.g, c.b) < 55) {
                        return true;
                    }
                    var bgImg = st.backgroundImage || '';
                    if (bgImg && bgImg !== 'none') {
                        var hexes = bgImg.match(/#[0-9a-f]{3,6}/gi) || [];
                        for (var hx = 0; hx < hexes.length; hx++) {
                            var h = hexes[hx].toLowerCase();
                            if (h === '#000' || h === '#000000' || h === '#0f1419' || h === '#111' || h === '#111111' || h === '#18181b') {
                                return true;
                            }
                        }
                    }
                } catch (e) {}
            }
            var svgs = el.querySelectorAll('svg');
            for (var sv = 0; sv < svgs.length; sv++) {
                var rectEls = svgs[sv].querySelectorAll('rect, circle, path');
                for (var re = 0; re < rectEls.length; re++) {
                    var fill = (rectEls[re].getAttribute('fill') || '').toLowerCase();
                    if (fill === '#000' || fill === '#000000' || fill === 'black' || fill === '#0f1419' || fill === '#111111' || fill === '#18181b') {
                        return true;
                    }
                }
            }
            return false;
        }

        function hasVibrantColorHue(el) {
            var warm = 0;
            var blue = 0;
            var red = 0;
            var blobs = [];
            var nodes = [el];
            var desc = el.querySelectorAll('div, span, svg, path, circle, rect, stop');
            for (var i = 0; i < desc.length && i < 32; i++) nodes.push(desc[i]);
            for (var j = 0; j < nodes.length; j++) {
                var n = nodes[j];
                try {
                    var st = window.getComputedStyle(n);
                    if (st.backgroundColor) blobs.push(st.backgroundColor);
                    if (st.backgroundImage && st.backgroundImage !== 'none') blobs.push(st.backgroundImage);
                } catch (e) {}
                if (n.getAttribute) {
                    var f = n.getAttribute('fill');
                    var sc = n.getAttribute('stop-color');
                    if (f) blobs.push(f);
                    if (sc) blobs.push(sc);
                }
            }
            var joined = blobs.join(' ').toLowerCase();
            var rgbMatches = joined.match(/rgba?\(\d+,\s*\d+,\s*\d+(?:,\s*[\d.]+)?\)/g) || [];
            for (var r = 0; r < rgbMatches.length; r++) {
                var c = parseRgbSample(rgbMatches[r]);
                if (!c) continue;
                var max = Math.max(c.r, c.g, c.b);
                var min = Math.min(c.r, c.g, c.b);
                if (max - min < 42) continue;
                if (c.b > c.r + 35 && c.b > 130) blue++;
                else if (c.r > 180 && c.g < 90 && c.b < 90) red++;
                else if (c.r > 165 && (c.g > 60 || c.b > 95)) warm++;
            }
            var imgs = el.querySelectorAll('img');
            for (var im = 0; im < imgs.length; im++) {
                var img = imgs[im];
                var src = (img.currentSrc || img.src || '').toLowerCase();
                if (src.indexOf('instagram') !== -1 || src.indexOf('telegram') !== -1 || src.indexOf('youtube') !== -1 || src.indexOf('tiktok') !== -1) {
                    warm++;
                }
            }
            return { warm: warm, blue: blue, red: red };
        }

        function collectTwitterCategoryStrip() {
            var maxBottom = window.innerHeight * 0.85;
            var allEls = document.querySelectorAll('button, a, [role="button"], div, span');
            var allCard = null;
            for (var i = 0; i < allEls.length; i++) {
                var el = allEls[i];
                if (!isElVisible(el)) continue;
                var r = el.getBoundingClientRect();
                if (r.top < 20 || r.bottom > maxBottom || r.width < 34 || r.width > 120 || r.height < 42 || r.height > 135) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'all') {
                    var cur = el;
                    for (var up = 0; up < 3 && cur && cur.parentElement && cur.parentElement !== document.body; up++) {
                        var pr = cur.parentElement.getBoundingClientRect();
                        if (pr.width >= 36 && pr.width <= 125 && pr.height >= 48 && pr.height <= 140) {
                            var pt = (cur.parentElement.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                            if (pt === 'all') cur = cur.parentElement; else break;
                        } else break;
                    }
                    allCard = cur;
                    break;
                }
            }
            if (!allCard || !allCard.parentElement) return { pills: [], isAllDark: false };
            var strip = allCard.parentElement;
            var kids = strip.children;
            var pills = [];
            var stripIdx = 0;
            for (var k = 0; k < kids.length; k++) {
                var child = kids[k];
                if (!isElVisible(child)) continue;
                var cr = child.getBoundingClientRect();
                if (cr.width < 32 || cr.height < 40) continue;
                var ct = (child.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (ct === 'all' || ct.indexOf('+') === 0 || ct === 'more' || ct === '...') continue;
                pills.push({ el: child, stripIndex: stripIdx++, text: ct, isDark: isDarkCardSurface(child) });
            }
            return { pills: pills, isAllDark: isDarkCardSurface(allCard) };
        }

        function scoreTwitterPill(el) {
            if (!el) return -100;
            var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
            if (txt === 'all' || txt.indexOf('+') === 0) return -100;

            var attrs = [];
            var attrEls = [el];
            var kids = el.querySelectorAll('img, svg, path, use, a, button, span, div');
            for (var i = 0; i < kids.length && i < 24; i++) attrEls.push(kids[i]);
            for (var j = 0; j < attrEls.length; j++) {
                var n = attrEls[j];
                if (!n || !n.getAttribute) continue;
                ['aria-label', 'title', 'alt', 'src', 'href', 'data-network', 'data-testid', 'class'].forEach(function(k) {
                    var v = n.getAttribute(k);
                    if (v) attrs.push(String(v).toLowerCase());
                });
            }
            var blob = attrs.join(' ');
            if (blob.indexOf('instagram') !== -1 || blob.indexOf('telegram') !== -1 ||
                blob.indexOf('youtube') !== -1 || blob.indexOf('tiktok') !== -1 ||
                /\bvk\b/.test(blob) || blob.indexOf('facebook') !== -1 ||
                blob.indexOf('threads') !== -1 || blob.indexOf('whatsapp') !== -1) {
                return -100;
            }
            var hues = hasVibrantColorHue(el);
            if (hues.warm > 0 || hues.blue > 0 || hues.red > 0) return -100;

            var score = 0;
            if (blob.indexOf('twitter') !== -1 || /\bx[-_ ]?logo\b/.test(blob) || /data-network="x"/.test(blob)) {
                score += 120;
            }
            var imgSrc = '';
            var imgs = el.querySelectorAll('img');
            for (var im = 0; im < imgs.length; im++) {
                imgSrc += ' ' + ((imgs[im].currentSrc || imgs[im].src || '').toLowerCase());
            }
            if (imgSrc.indexOf('/x.') !== -1 || imgSrc.indexOf('x-twitter') !== -1 || imgSrc.indexOf('twitter') !== -1) {
                score += 100;
            }
            if (hasDarkIconBox(el)) {
                score += 65;
            }
            var hasSvg = el.querySelectorAll('svg').length > 0;
            if (hasSvg && hues.warm === 0 && hues.blue === 0 && hues.red === 0) {
                score += 25;
            }
            if (/^\d+$/.test(txt)) {
                score += 10;
            }
            return score;
        }

        function isTwitterHeaderActive() {
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            if (/X\s*\(\s*Twitter\s*\)[\s\r\n]+\d+\s+tasks?\s*[•·]\s*@/i.test(bodyText) ||
                /Twitter[\s\r\n]+\d+\s+tasks?\s*[•·]\s*@/i.test(bodyText)) {
                return true;
            }
            if (/all networks[\s\r\n]+\d+\s+tasks?/i.test(bodyText)) {
                return false;
            }
            if (/Instagram[\s\r\n]+\d+\s+tasks?\s*[•·]\s*@/i.test(bodyText)) {
                return false;
            }
            var strip = collectTwitterCategoryStrip();
            var twDark = false;
            var otherDark = false;
            for (var i = 0; i < strip.pills.length; i++) {
                var p = strip.pills[i];
                if (p.isDark) {
                    if (scoreTwitterPill(p.el) >= 35) twDark = true;
                    else otherDark = true;
                }
            }
            return !strip.isAllDark && twDark && !otherDark;
        }
    """

    private const val TWITTER_ROW_MATCHER_JS = """
        function isTwitterFollowText(rawLower) {
            if (!rawLower) return false;
            if (rawLower.indexOf('comment') !== -1 ||
                rawLower.indexOf('like on') !== -1 ||
                rawLower.indexOf('repost') !== -1 ||
                rawLower.indexOf('retweet') !== -1 ||
                rawLower.indexOf('quote') !== -1 ||
                rawLower.indexOf('reply') !== -1 ||
                rawLower.indexOf('higher pay') !== -1 ||
                rawLower.indexOf('level a opens') !== -1) {
                return false;
            }
            return rawLower.indexOf('follow on x/twitter') !== -1 ||
                rawLower.indexOf('follow on twitter') !== -1 ||
                rawLower.indexOf('follow on x ') !== -1 ||
                rawLower === 'follow on x';
        }

        function resolveClickableRow(el) {
            if (!el) return el;
            var bestRow = el;
            var cur = el;
            for (var up = 0; up < 5 && cur && cur.parentElement && cur.parentElement !== document.body; up++) {
                var par = cur.parentElement;
                if (par.closest && par.closest('[role="dialog"], [aria-modal="true"]')) break;
                var pr = par.getBoundingClientRect();
                if (pr.height > 180 || pr.width < 140) break;
                var pt = (par.innerText || '').replace(/\s+/g, ' ').trim();
                var ptl = pt.toLowerCase();
                if (pt.length > 300 ||
                    ptl.indexOf('top reward') !== -1 ||
                    ptl.indexOf('task in progress') !== -1 ||
                    ptl.indexOf('all networks') !== -1 ||
                    ptl.indexOf('higher pay') !== -1 ||
                    /tasks?\s*[•·]\s*@/.test(ptl)) {
                    break;
                }
                var tag = (par.tagName || '').toLowerCase();
                var role = (par.getAttribute && (par.getAttribute('role') || '').toLowerCase()) || '';
                if (tag === 'button' || tag === 'a' || role === 'button') return par;
                try {
                    if (window.getComputedStyle(par).cursor === 'pointer') bestRow = par;
                } catch (e) {}
                cur = par;
            }
            return bestRow;
        }

        function findBestTwitterFollowRow(skippedHandles) {
            var skipMap = {};
            if (skippedHandles && skippedHandles.length) {
                for (var sk = 0; sk < skippedHandles.length; sk++) {
                    var h = (skippedHandles[sk] || '').toLowerCase().trim();
                    if (h) skipMap[h] = true;
                }
            }
            var nodes = document.querySelectorAll('a, button, [role="button"], div, li, article');
            var best = null;
            var bestTop = 99999999;
            var bestArea = 99999999;
            var totalRows = 0;
            var seenTops = [];
            for (var i = 0; i < nodes.length; i++) {
                var el = nodes[i];
                if (!isElVisible(el)) continue;
                if (el.closest && el.closest('[role="dialog"], [aria-modal="true"]')) continue;
                var r = el.getBoundingClientRect();
                if (r.width < 140 || r.height < 32 || r.height > 260) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                var txtL = txt.toLowerCase();
                if (txt.length > 300 ||
                    /tasks?\s*[•·]\s*@/.test(txtL) ||
                    txtL.indexOf('top reward') !== -1 ||
                    txtL.indexOf('task in progress') !== -1 ||
                    txtL.indexOf('all networks') !== -1 ||
                    txtL.indexOf('higher pay') !== -1 ||
                    txtL.indexOf('level a opens') !== -1) {
                    continue;
                }
                if (!isTwitterFollowText(txtL)) continue;
                if (txt.indexOf('$') === -1 && txtL.indexOf('left') === -1 && txt.indexOf('@') === -1) continue;

                var dupTop = false;
                for (var s = 0; s < seenTops.length; s++) {
                    if (Math.abs(seenTops[s] - r.top) < 12) { dupTop = true; break; }
                }
                if (!dupTop) { seenTops.push(r.top); totalRows++; }

                var handles = txtL.match(/@[a-z0-9_]{2,30}/g) || [];
                var skipped = false;
                for (var hi = 0; hi < handles.length; hi++) {
                    if (skipMap[handles[hi]]) { skipped = true; break; }
                }
                if (skipped) continue;

                var area = r.width * r.height;
                if (r.top < bestTop - 15 || (Math.abs(r.top - bestTop) <= 15 && area < bestArea)) {
                    bestTop = r.top;
                    bestArea = area;
                    best = el;
                }
            }
            return { best: resolveClickableRow(best), totalRows: totalRows };
        }
    """

    val INSPECT_TWITTER_MAIN_PAGE = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TWITTER_STRIP_HELPER_JS
            $TWITTER_ROW_MATCHER_JS
            var url = window.location.href || '';
            var path = window.location.pathname || '';
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = bodyText.toLowerCase();

            var isCaptcha = lower.indexOf('verify you are human') !== -1 ||
                            (lower.indexOf('cloudflare') !== -1 && lower.indexOf('checking your browser') !== -1) ||
                            !!document.querySelector('iframe[src*="challenges.cloudflare"], iframe[src*="hcaptcha"], iframe[src*="recaptcha"]');

            var isOnTasks = path.indexOf('/tasks') === 0 || lower.indexOf('all networks') !== -1 || /x\s*\(\s*twitter\s*\)/i.test(bodyText);
            var isLoggedOut = lower.indexOf('sign in') !== -1 && lower.indexOf('create account') !== -1 && !isOnTasks;

            var balMatch = bodyText.match(/\$\d+\.\d{2,6}/);
            var balanceText = balMatch ? balMatch[0] : '';

            var twHeaderMatch = bodyText.match(/X\s*\(\s*Twitter\s*\)[\s\r\n]+(\d+)\s+tasks?\s*[•·]\s*@/i) ||
                                bodyText.match(/Twitter[\s\r\n]+(\d+)\s+tasks?\s*[•·]\s*@/i);
            var headerTaskCount = twHeaderMatch ? (parseInt(twHeaderMatch[1], 10) || 0) : 0;

            var dialog = document.querySelector('[role="dialog"], [aria-modal="true"]');
            var modalText = dialog && isElVisible(dialog) ? (dialog.innerText || '') : '';
            var modalLower = modalText.toLowerCase();
            var hasModal = modalText.trim().length > 10;

            var modalType = 'none';
            var taskReward = 0.0;
            var taskHandle = '';
            var profileUrl = '';
            if (hasModal) {
                var rMatch = modalText.match(/\$(\d+\.\d{2,6})/);
                if (rMatch) taskReward = parseFloat(rMatch[1]) || 0.0;
                var hMatch = modalText.match(/@[A-Za-z0-9_]{2,30}/);
                if (hMatch) taskHandle = hMatch[0];
                var linkEl = dialog.querySelector('a[href*="x.com/"], a[href*="twitter.com/"]');
                if (linkEl && linkEl.getAttribute('href')) {
                    profileUrl = linkEl.getAttribute('href');
                } else {
                    var uMatch = modalText.match(/(?:https?:\/\/)?(?:www\.)?(?:x\.com|twitter\.com)\/[A-Za-z0-9_]{1,30}/i);
                    if (uMatch) {
                        profileUrl = uMatch[0].indexOf('http') === 0 ? uMatch[0] : ('https://' + uMatch[0]);
                    } else if (taskHandle) {
                        profileUrl = 'https://x.com/' + taskHandle.replace('@', '');
                    }
                }
                var hasStartBtn = false;
                var hasCheckFollowBtn = false;
                var dBtns = dialog.querySelectorAll('button, [role="button"], a');
                for (var bi = 0; bi < dBtns.length; bi++) {
                    var db = dBtns[bi];
                    if (!isElVisible(db)) continue;
                    var dt = (db.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (/^start(\b|\s|[•·$])/.test(dt) && dt.indexOf('started') === -1 && dt.length <= 36) {
                        hasStartBtn = true;
                    }
                    if (dt.indexOf('check my follow') !== -1) {
                        hasCheckFollowBtn = true;
                    }
                }
                if (modalLower.indexOf('you have another task in progress') !== -1 || modalLower.indexOf('open that task') !== -1) {
                    modalType = 'another_task';
                } else if (modalLower.indexOf('all places are taken') !== -1 || modalLower.indexOf('places are taken') !== -1) {
                    modalType = 'all_places_taken';
                } else if (modalLower.indexOf('on review') !== -1 || modalLower.indexOf('sent for review') !== -1 || modalLower.indexOf('next task') !== -1) {
                    modalType = 'review';
                } else if (hasStartBtn || modalLower.indexOf('the link opens after you start') !== -1) {
                    modalType = 'start';
                } else if (hasCheckFollowBtn || modalLower.indexOf('check my follow') !== -1) {
                    modalType = 'in_progress';
                } else if (modalLower.indexOf('open the profile and follow') !== -1 && modalLower.indexOf('in progress') !== -1) {
                    modalType = 'in_progress';
                } else if (modalLower.indexOf('start') !== -1) {
                    modalType = 'start';
                }
            }

            var isCheckingPaused = lower.indexOf('your follows are being checked') !== -1;
            var isTasksPaused = lower.indexOf('tasks are paused') !== -1 || lower.indexOf('rate limit') !== -1;
            var hasTaskInProgressBanner = lower.indexOf('task in progress') !== -1 && lower.indexOf('continue') !== -1;

            var rowRes = findBestTwitterFollowRow([]);
            var hasFollowRows = rowRes.totalRows > 0;

            return JSON.stringify({
                url: url,
                isCaptcha: isCaptcha,
                isLoggedOut: isLoggedOut,
                isOnTasks: isOnTasks,
                isTwitterSelected: isTwitterHeaderActive(),
                headerTaskCount: headerTaskCount,
                hasFollowRows: hasFollowRows,
                totalFollowRows: rowRes.totalRows,
                hasModal: hasModal,
                modalType: modalType,
                taskReward: taskReward,
                taskHandle: taskHandle,
                profileUrl: profileUrl,
                balanceText: balanceText,
                isCheckingPaused: isCheckingPaused,
                isTasksPaused: isTasksPaused,
                hasTaskInProgressBanner: hasTaskInProgressBanner
            });
        })();
    """.trimIndent()

    fun findTwitterCategoryCoordsScript(wrongIndicesJson: String = "[]"): String = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TWITTER_STRIP_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-tw-card="1"]');
            for (var p = 0; p < prev.length; p++) prev[p].removeAttribute('data-pr-tw-card');
            if (isTwitterHeaderActive()) {
                return JSON.stringify({ found: false, alreadySelected: true, scrolled: false, matchedIndex: -1, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }
            var excluded = {};
            var wl = $wrongIndicesJson;
            if (wl && wl.length) {
                for (var w = 0; w < wl.length; w++) excluded[wl[w]] = true;
            }
            var strip = collectTwitterCategoryStrip();
            var bestIdx = -1;
            var bestStripIdx = -1;
            var bestScore = -9999;
            for (var i = 0; i < strip.pills.length; i++) {
                if (excluded[strip.pills[i].stripIndex]) continue;
                var sc = scoreTwitterPill(strip.pills[i].el);
                if (sc > bestScore) {
                    bestScore = sc;
                    bestIdx = i;
                    bestStripIdx = strip.pills[i].stripIndex;
                }
            }
            if (bestIdx >= 0 && bestScore >= 35) {
                var targetEl = strip.pills[bestIdx].el;
                targetEl.setAttribute('data-pr-tw-card', '1');
                var didScroll = false;
                var r = targetEl.getBoundingClientRect();
                if (r.top < 50 || r.bottom > window.innerHeight * 0.85) {
                    try { targetEl.scrollIntoView({ behavior: 'instant', block: 'center' }); didScroll = true; } catch (e) {}
                }
                var nr = targetEl.getBoundingClientRect();
                return JSON.stringify({
                    found: true,
                    alreadySelected: false,
                    scrolled: didScroll,
                    matchedIndex: bestStripIdx,
                    x: nr.left + nr.width / 2,
                    y: nr.top + nr.height / 2,
                    width: nr.width,
                    height: nr.height,
                    innerWidth: window.innerWidth,
                    innerHeight: window.innerHeight
                });
            }
            return JSON.stringify({ found: false, alreadySelected: false, scrolled: false, matchedIndex: -1, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val CLICK_TWITTER_CATEGORY_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var card = document.querySelector('[data-pr-tw-card="1"]');
            if (card && isElVisible(card)) {
                var target = card.querySelector('button, a, [role="button"]') || card;
                try {
                    ['pointerdown', 'mousedown', 'pointerup', 'mouseup'].forEach(function(type) {
                        target.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, view: window }));
                    });
                } catch (e) {}
                target.click();
                if (target !== card) { try { card.click(); } catch (e) {} }
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    fun scrollToFirstTwitterFollowTaskScript(skippedJson: String = "[]"): String = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TWITTER_ROW_MATCHER_JS
            var prev = document.querySelectorAll('[data-pr-tw-row="1"]');
            for (var p = 0; p < prev.length; p++) prev[p].removeAttribute('data-pr-tw-row');
            var res = findBestTwitterFollowRow($skippedJson);
            if (!res.best) {
                return JSON.stringify({ found: false, totalFollowRows: res.totalRows });
            }
            res.best.setAttribute('data-pr-tw-row', '1');
            try { res.best.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (e) { res.best.scrollIntoView(true); }
            return JSON.stringify({ found: true, totalFollowRows: res.totalRows });
        })();
    """.trimIndent()

    val MEASURE_FIRST_TWITTER_FOLLOW_TASK = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TWITTER_ROW_MATCHER_JS
            var el = document.querySelector('[data-pr-tw-row="1"]') || findBestTwitterFollowRow([]).best;
            if (!el) return JSON.stringify({ found: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            var nr = el.getBoundingClientRect();
            return JSON.stringify({
                found: nr.width > 0 && nr.height > 0,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val CLICK_FIRST_TWITTER_FOLLOW_TASK_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TWITTER_ROW_MATCHER_JS
            var el = document.querySelector('[data-pr-tw-row="1"]') || findBestTwitterFollowRow([]).best;
            if (el) {
                try {
                    ['pointerdown', 'mousedown', 'pointerup', 'mouseup'].forEach(function(type) {
                        el.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, view: window }));
                    });
                } catch (e) {}
                el.click();
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    val FIND_TWITTER_START_BUTTON_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var scope = document.querySelector('[role="dialog"], [aria-modal="true"]') || document;
            var btns = scope.querySelectorAll('button, [role="button"], a');
            var best = null;
            var bestBottom = -1;
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 80 || r.height < 28) continue;
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim();
                var tl = t.toLowerCase();
                if (/^start(\b|\s|[•·$])/.test(tl) && tl.indexOf('started') === -1 && tl.length <= 40) {
                    if (r.bottom > bestBottom) {
                        bestBottom = r.bottom;
                        best = b;
                    }
                }
            }
            if (!best) {
                return JSON.stringify({ found: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }
            best.setAttribute('data-pr-tw-start', '1');
            var br = best.getBoundingClientRect();
            if (br.top < 10 || br.bottom > window.innerHeight - 10) {
                try { best.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (e) {}
            }
            var nr = best.getBoundingClientRect();
            return JSON.stringify({
                found: true,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val CLICK_TWITTER_START_BUTTON_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var best = document.querySelector('[data-pr-tw-start="1"]');
            if (!best || !isElVisible(best)) {
                var scope = document.querySelector('[role="dialog"], [aria-modal="true"]') || document;
                var btns = scope.querySelectorAll('button, [role="button"], a');
                for (var i = 0; i < btns.length; i++) {
                    var b = btns[i];
                    if (!isElVisible(b)) continue;
                    var tl = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (/^start(\b|\s|[•·$])/.test(tl) && tl.indexOf('started') === -1 && tl.length <= 40) {
                        best = b;
                        break;
                    }
                }
            }
            if (best) {
                try {
                    ['pointerdown', 'mousedown', 'pointerup', 'mouseup'].forEach(function(type) {
                        best.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, view: window }));
                    });
                } catch (e) {}
                best.click();
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    val FIND_X_PROFILE_LINK_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var dialog = document.querySelector('[role="dialog"], [aria-modal="true"]') || document;
            var candidates = dialog.querySelectorAll('a[href*="x.com"], a[href*="twitter.com"], button, [role="button"], div, span');
            var best = null;
            var bestArea = 99999999;
            for (var i = 0; i < candidates.length; i++) {
                var el = candidates[i];
                if (!isElVisible(el)) continue;
                var aria = (el.getAttribute && (el.getAttribute('aria-label') || '').toLowerCase()) || '';
                if (aria.indexOf('copy') !== -1) continue;
                var href = (el.getAttribute && el.getAttribute('href')) || '';
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                var tl = txt.toLowerCase();
                var matches = (href.indexOf('x.com/') !== -1 || href.indexOf('twitter.com/') !== -1) ||
                              ((tl.indexOf('x.com/') !== -1 || tl.indexOf('twitter.com/') !== -1) && txt.length < 100);
                if (!matches) continue;
                var r = el.getBoundingClientRect();
                if (r.width < 60 || r.height < 20 || r.height > 90) continue;
                var area = r.width * r.height;
                if (area < bestArea) { bestArea = area; best = el; }
            }
            if (!best) return JSON.stringify({ found: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            best.setAttribute('data-pr-tw-link', '1');
            var nr = best.getBoundingClientRect();
            // Aim squarely at the left ~28% (strictly within left 40%) away from the right-hand copy icon
            var safeTapX = nr.left + Math.min(Math.max(nr.width * 0.28, 22), nr.width * 0.38);
            return JSON.stringify({
                found: true,
                x: safeTapX,
                y: nr.top + nr.height / 2,
                width: Math.max(nr.width * 0.35, 36),
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val FIND_CHECK_FOLLOW_SAFE_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var scope = document.querySelector('[role="dialog"], [aria-modal="true"]') || document;
            var btns = scope.querySelectorAll('button, [role="button"], a');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 80 || r.height < 28) continue;
                var tl = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (tl.indexOf('check my follow') !== -1) {
                    b.setAttribute('data-pr-tw-check', '1');
                    if (r.top < 10 || r.bottom > window.innerHeight - 10) {
                        try { b.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (e) {}
                    }
                    var nr = b.getBoundingClientRect();
                    // Tap lower-center (70% height) so transient black "Task started" toast on top edge never blocks the tap
                    var safeY = nr.top + nr.height * 0.70;
                    return JSON.stringify({
                        found: true,
                        x: nr.left + nr.width / 2,
                        y: safeY,
                        width: nr.width,
                        height: nr.height * 0.45,
                        innerWidth: window.innerWidth,
                        innerHeight: window.innerHeight
                    });
                }
            }
            return JSON.stringify({ found: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val CLICK_CHECK_FOLLOW_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btn = document.querySelector('[data-pr-tw-check="1"]');
            if (!btn || !isElVisible(btn)) {
                var scope = document.querySelector('[role="dialog"], [aria-modal="true"]') || document;
                var btns = scope.querySelectorAll('button, [role="button"], a');
                for (var i = 0; i < btns.length; i++) {
                    var b = btns[i];
                    if (!isElVisible(b)) continue;
                    var tl = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (tl.indexOf('check my follow') !== -1) {
                        btn = b;
                        break;
                    }
                }
            }
            if (btn) {
                try {
                    ['pointerdown', 'mousedown', 'pointerup', 'mouseup'].forEach(function(type) {
                        btn.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, view: window }));
                    });
                } catch (e) {}
                btn.click();
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    val INSPECT_X_PROFILE = """
        (function() {
            $VISIBILITY_HELPER_JS
            var url = window.location.href || '';
            var path = (window.location.pathname || '').toLowerCase();
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = bodyText.toLowerCase();

            var isLogin = path.indexOf('/i/flow/login') !== -1 ||
                          path.indexOf('/login') === 0 ||
                          !!document.querySelector('input[autocomplete="username"], input[name="text"]');
            var isUnavailable = lower.indexOf('this account doesn\'t exist') !== -1 ||
                                lower.indexOf('account suspended') !== -1 ||
                                lower.indexOf('page doesn\'t exist') !== -1;
            var isRateLimited = lower.indexOf('unable to follow more people') !== -1 ||
                                lower.indexOf('rate limit exceeded') !== -1 ||
                                lower.indexOf('something went wrong. try reloading') !== -1;

            var followState = 'loading';
            var bx = 0;
            var by = 0;
            var bw = 0;
            var bh = 0;
            var btns = document.querySelectorAll('[data-testid$="-follow"], [data-testid$="-unfollow"], button[aria-label^="Follow @"], [role="button"][aria-label^="Follow @"], button[aria-label^="Following @"], [role="button"][aria-label^="Following @"], button, [role="button"]');
            var bestScore = -1;
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 52 || r.height < 26 || r.top < 0 || r.top > window.innerHeight * 0.9) continue;
                var testId = (b.getAttribute('data-testid') || '').toLowerCase();
                var aria = (b.getAttribute('aria-label') || '').toLowerCase();
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t === 'following' || t === 'pending' || testId.endsWith('-unfollow') || aria.indexOf('following @') === 0) {
                    if (followState !== 'follow') followState = 'following';
                } else {
                    var isStrongFollow = testId.endsWith('-follow') || aria.indexOf('follow @') === 0;
                    var isExactText = (t === 'follow' || t === 'follow back');
                    if ((isStrongFollow && t.indexOf('following') === -1 && t.indexOf('pending') === -1 && t.indexOf('unfollow') === -1) || isExactText) {
                        var sc = (isStrongFollow ? 10 : 0) + (isExactText ? 5 : 0);
                        if (sc > bestScore) {
                            bestScore = sc;
                            followState = 'follow';
                            bx = r.left + r.width / 2;
                            by = r.top + r.height / 2;
                            bw = r.width;
                            bh = r.height;
                        }
                    }
                }
            }
            return JSON.stringify({
                url: url,
                isLogin: isLogin,
                isUnavailable: isUnavailable,
                isRateLimited: isRateLimited,
                followState: followState,
                x: bx,
                y: by,
                width: bw,
                height: bh,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val FALLBACK_CLICK_X_FOLLOW = """
        (function() {
            $VISIBILITY_HELPER_JS
            var priority = document.querySelectorAll('[data-testid$="-follow"], button[aria-label^="Follow @"], [role="button"][aria-label^="Follow @"]');
            for (var p = 0; p < priority.length; p++) {
                var pb = priority[p];
                if (!isElVisible(pb)) continue;
                var pt = (pb.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (pt.indexOf('following') === -1 && pt.indexOf('pending') === -1 && pt.indexOf('unfollow') === -1) {
                    pb.click();
                    return 'clicked';
                }
            }
            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 52 || r.height < 26 || r.top < 0 || r.top > window.innerHeight * 0.9) continue;
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t === 'follow' || t === 'follow back') {
                    b.click();
                    return 'clicked';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()
}
