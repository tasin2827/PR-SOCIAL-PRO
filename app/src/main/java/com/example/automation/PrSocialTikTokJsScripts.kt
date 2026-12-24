package com.example.automation

object PrSocialTikTokJsScripts {

    private const val TT_TASK_FILTER_HELPER_JS = """
        var STRICT_TT_FOLLOW_WHITELIST_RE = /\bfollow on tiktok\b/i;
        var STRICT_TT_FORBIDDEN_TASK_RE = /\b(comment|custom comment|like|repost|share|save|duet|stitch|коммент|лайк|репост)\b/i;
        var TT_FORBIDDEN_ICON_ATTR_RE = /(comment|message-circle|message-square|chat|speech|bubble|heart|thumb|like|repeat|repost|share)/i;

        function isForbiddenTtTaskText(rawText) {
            if (!rawText) return false;
            var txtL = rawText.toLowerCase();
            if (STRICT_TT_FORBIDDEN_TASK_RE.test(txtL)) return true;
            return txtL.indexOf('comment') !== -1 ||
                txtL.indexOf('custom comment') !== -1 ||
                txtL.indexOf('like') !== -1 ||
                txtL.indexOf('repost') !== -1 ||
                txtL.indexOf('share') !== -1 ||
                txtL.indexOf('коммент') !== -1 ||
                txtL.indexOf('лайк') !== -1 ||
                txtL.indexOf('higher pay') !== -1 ||
                txtL.indexOf('level a opens') !== -1;
        }

        function isForbiddenTtModalText(rawText) {
            if (!rawText) return false;
            var txtL = rawText.toLowerCase();
            if (STRICT_TT_FORBIDDEN_TASK_RE.test(txtL)) return true;
            return txtL.indexOf('like on') !== -1 ||
                txtL.indexOf('comment on') !== -1 ||
                txtL.indexOf('custom comment') !== -1 ||
                txtL.indexOf('repost on') !== -1 ||
                txtL.indexOf('leave a comment') !== -1 ||
                txtL.indexOf('paste the comment') !== -1 ||
                txtL.indexOf('like the video') !== -1 ||
                txtL.indexOf('like the post') !== -1;
        }

        function hasForbiddenTtTaskIconBadge(el) {
            if (!el || !el.querySelectorAll) return false;
            var icons = el.querySelectorAll('svg, img, i, span[data-lucide], span[data-icon]');
            for (var ic = 0; ic < icons.length; ic++) {
                var nd = icons[ic];
                var meta = (
                    (nd.getAttribute('data-lucide') || '') + ' ' +
                    (nd.getAttribute('data-icon') || '') + ' ' +
                    (nd.getAttribute('aria-label') || '') + ' ' +
                    (nd.getAttribute('title') || '') + ' ' +
                    (nd.getAttribute('alt') || '') + ' ' +
                    (nd.getAttribute('src') || '') + ' ' +
                    ((nd.className && typeof nd.className === 'string') ? nd.className : (nd.className && nd.className.baseVal ? nd.className.baseVal : ''))
                ).toLowerCase();
                if (TT_FORBIDDEN_ICON_ATTR_RE.test(meta)) return true;
                if ((nd.tagName || '').toLowerCase() === 'svg') {
                    var ir = nd.getBoundingClientRect();
                    if (ir.width > 28 || ir.height > 28) continue;
                    var hasCircle = !!nd.querySelector('circle');
                    var hasLine = !!nd.querySelector('line');
                    var hasRect = !!nd.querySelector('rect');
                    if (hasCircle && hasLine) continue; // User+ follow badge
                    if (!hasCircle && !hasLine && !hasRect) {
                        var paths = nd.querySelectorAll('path');
                        for (var pi = 0; pi < paths.length; pi++) {
                            var pd = (paths[pi].getAttribute('d') || '').toLowerCase();
                            if (pd.indexOf('m19 14') !== -1 ||
                                pd.indexOf('m20.84') !== -1 ||
                                pd.indexOf('m12 21.35') !== -1 ||
                                pd.indexOf('m21 15a2') !== -1 ||
                                pd.indexOf('m21 11.5') !== -1 ||
                                pd.indexOf('m7.9 20') !== -1 ||
                                pd.indexOf('m2.992 16.342') !== -1 ||
                                pd.indexOf('m2 9.5a5.5') !== -1) {
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }

        function isStrictTikTokFollowRow(el, normalizedText) {
            if (!el || !normalizedText) return false;
            if (normalizedText.length >= 300) return false;
            var txtL = normalizedText.toLowerCase();
            if (/tasks?\s*[•·]\s*@/.test(txtL) ||
                txtL.indexOf('top reward') !== -1 ||
                txtL.indexOf('task in progress') !== -1 ||
                txtL.indexOf('all networks') !== -1) {
                return false;
            }
            if (!STRICT_TT_FOLLOW_WHITELIST_RE.test(normalizedText)) return false;
            if (isForbiddenTtTaskText(txtL)) return false;
            if (txtL.split('follow on tiktok').length - 1 !== 1) return false;
            if (normalizedText.indexOf('$') === -1 && txtL.indexOf('left') === -1 && normalizedText.indexOf('@') === -1) return false;
            if (hasForbiddenTtTaskIconBadge(el)) return false;
            return true;
        }

        function isForbiddenTikTokTaskRow(el, normalizedText) {
            if (!el || !normalizedText) return false;
            if (normalizedText.length >= 300) return false;
            var txtL = normalizedText.toLowerCase();
            if (/tasks?\s*[•·]\s*@/.test(txtL) ||
                txtL.indexOf('top reward') !== -1 ||
                txtL.indexOf('task in progress') !== -1 ||
                txtL.indexOf('all networks') !== -1 ||
                txtL.indexOf('higher pay') !== -1 ||
                txtL.indexOf('level a opens') !== -1) {
                return false;
            }
            var hasMeta = normalizedText.indexOf('$') !== -1 || txtL.indexOf('left') !== -1 || normalizedText.indexOf('@') !== -1;
            if (!hasMeta) return false;
            return txtL.indexOf('tiktok') !== -1 && (isForbiddenTtTaskText(txtL) || hasForbiddenTtTaskIconBadge(el));
        }
    """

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

    private const val FIND_CONTINUE_BUTTON_HELPER_JS = """
        function findContinueButton(resetScroll) {
            var bodyLower = ((document.body && document.body.innerText) ? document.body.innerText : '').toLowerCase();
            if (bodyLower.indexOf('task in progress') === -1) return null;
            if (resetScroll) {
                try {
                    var allScrolls = document.querySelectorAll('*');
                    for (var sc = 0; sc < allScrolls.length; sc++) {
                        var se = allScrolls[sc];
                        if (se.scrollTop > 0 && se.scrollHeight > se.clientHeight) {
                            se.scrollTop = 0;
                        }
                    }
                    window.scrollTo(0, 0);
                } catch (e) {}
            }
            var candidates = document.querySelectorAll('button, a, [role="button"], div, span');
            var bestTarget = null;
            var bestScore = -99999999;
            for (var i = 0; i < candidates.length; i++) {
                var el = candidates[i];
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt !== 'continue') continue;
                if (el.closest && el.closest('[role="dialog"], [aria-modal="true"]')) continue;
                try {
                    var est = window.getComputedStyle(el);
                    if (est.display === 'none' || est.visibility === 'hidden' || parseFloat(est.opacity || '1') <= 0.1) continue;
                } catch (e) {}
                var target = el;
                var cur = el;
                for (var cw = 0; cw < 4 && cur && cur.parentElement && cur.parentElement !== document.body; cw++) {
                    var par = cur.parentElement;
                    var pTxt = (par.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (pTxt !== 'continue') break;
                    var pRect = par.getBoundingClientRect();
                    if (pRect.width > 240 || pRect.height > 85) break;
                    target = par;
                    cur = par;
                }
                if (target.closest && target.closest('[role="dialog"], [aria-modal="true"]')) continue;
                var rect = target.getBoundingClientRect();
                if (rect.width < 40 || rect.width > 240 || rect.height < 24 || rect.height > 85) continue;
                var inBanner = false;
                var onRightSide = false;
                var p = target.parentElement;
                for (var lv = 0; lv < 6 && p && p !== document.body; lv++) {
                    var pt = (p.innerText || '').toLowerCase();
                    var pr = p.getBoundingClientRect();
                    if (pr.height <= 260 && pt.indexOf('task in progress') !== -1) {
                        inBanner = true;
                        if (rect.left >= pr.left + pr.width * 0.45) onRightSide = true;
                        break;
                    }
                    p = p.parentElement;
                }
                var tag = (target.tagName || '').toLowerCase();
                var role = (target.getAttribute && (target.getAttribute('role') || '').toLowerCase()) || '';
                var isSemanticBtn = (tag === 'button' || tag === 'a' || role === 'button') ? 1 : 0;
                var score = (inBanner ? 1000000 : 0) + (onRightSide ? 200000 : 0) + (isSemanticBtn * 50000) + Math.min(rect.width * rect.height, 20000);
                if (score > bestScore) {
                    bestScore = score;
                    bestTarget = target;
                }
            }
            return bestTarget;
        }

        function isInsideTaskBannerOrNotice(el) {
            var cur = el;
            for (var lv = 0; lv < 4 && cur && cur !== document.body; lv++) {
                var cr = cur.getBoundingClientRect();
                if (cr.height > 220 && lv > 0) break;
                var ct = (cur.innerText || '').toLowerCase();
                if ((ct.indexOf('task in progress') !== -1 && ct.indexOf('continue') !== -1) ||
                    ct.indexOf('हिन्दी') !== -1) {
                    return true;
                }
                cur = cur.parentElement;
            }
            return false;
        }
    """

    private const val TT_CATEGORY_STRIP_HELPER_JS = """
        function isCategoryPillDark(el) {
            if (!el) return false;
            var cls = (el.className && typeof el.className === 'string') ? el.className.toLowerCase() : '';
            if (el.getAttribute('aria-selected') === 'true' || el.getAttribute('aria-pressed') === 'true') return true;
            if (cls.indexOf('bg-black') !== -1 || cls.indexOf('bg-gray-900') !== -1 || cls.indexOf('bg-neutral-900') !== -1 || cls.indexOf('active') !== -1) {
                return true;
            }
            try {
                var bg = window.getComputedStyle(el).backgroundColor || '';
                var m = bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/);
                if (m) {
                    var lum = (parseInt(m[1], 10) + parseInt(m[2], 10) + parseInt(m[3], 10)) / 3;
                    if (lum < 85) return true;
                }
            } catch (e) {}
            return false;
        }

        function collectTtNetworkStripInfo() {
            var maxStripBottom = window.innerHeight * 0.78;
            var candidates = document.querySelectorAll('button, a, [role="button"], div, span');
            var stripContainer = null;
            var allCardEl = null;
            var allCardRect = null;
            var bestStripScore = -1;

            for (var j = 0; j < candidates.length; j++) {
                var c = candidates[j];
                if (!isElVisible(c)) continue;
                var txt = (c.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt !== 'all') continue;
                var cr = c.getBoundingClientRect();
                if (cr.top < 40 || cr.bottom > maxStripBottom) continue;
                if (cr.width < 12 || cr.width > 190 || cr.height < 10 || cr.height > 170) continue;

                var card = c;
                for (var up = 0; up < 6 && card && card.parentElement && card.parentElement !== document.body; up++) {
                    var p = card.parentElement;
                    var pTextL = (p.innerText || '').toLowerCase();
                    if (pTextL.indexOf('my tasks') !== -1 && pTextL.indexOf('wallet') !== -1) break;
                    var cardRect = card.getBoundingClientRect();
                    if (cardRect.top >= 40 && cardRect.bottom <= maxStripBottom &&
                        cardRect.width >= 40 && cardRect.width <= 190 &&
                        cardRect.height >= 48 && cardRect.height <= 170 &&
                        p.children.length >= 2 && p.children.length <= 12) {
                        var horizCards = [];
                        var hasDigitSibling = false;
                        for (var s = 0; s < p.children.length; s++) {
                            var sib = p.children[s];
                            if (!isElVisible(sib)) continue;
                            var sr = sib.getBoundingClientRect();
                            if (sr.width >= 40 && sr.width <= 190 &&
                                sr.height >= 48 && sr.height <= 170 &&
                                Math.abs(sr.top - cardRect.top) < 36 &&
                                (sib === card || sr.left >= cardRect.right - 12 || sr.right <= cardRect.left + 12)) {
                                horizCards.push(sib);
                                if (sib !== card && /\d/.test(sib.innerText || '')) hasDigitSibling = true;
                            }
                        }
                        if (horizCards.length >= 2 && horizCards.length <= 12 && hasDigitSibling) {
                            var stripScore = horizCards.length * 100 - up;
                            if (stripScore > bestStripScore) {
                                bestStripScore = stripScore;
                                stripContainer = p;
                                allCardEl = card;
                                allCardRect = cardRect;
                                break;
                            }
                        }
                    }
                    card = p;
                }
            }

            var pills = [];
            var isAllDark = allCardEl ? isCategoryPillDark(allCardEl) : false;
            if (stripContainer && allCardRect) {
                for (var k = 0; k < stripContainer.children.length; k++) {
                    var child = stripContainer.children[k];
                    if (child === allCardEl || !isElVisible(child)) continue;
                    var r = child.getBoundingClientRect();
                    if (r.width < 40 || r.width > 190 || r.height < 48 || r.height > 170) continue;
                    if (Math.abs(r.top - allCardRect.top) >= 36) continue;
                    var stxt = (child.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (stxt === 'all' || /^all\b/.test(stxt) || stxt.indexOf('+') !== -1 ||
                        stxt.indexOf('...') !== -1 || stxt.indexOf('•••') !== -1) {
                        continue;
                    }
                    pills.push({ el: child, rect: r, stripIndex: k, isDark: isCategoryPillDark(child) });
                }
                pills.sort(function(a, b) { return a.rect.left - b.rect.left; });
            }
            return { pills: pills, isAllDark: isAllDark };
        }

        function parseLuminanceRgb(bg) {
            if (!bg) return -1;
            var m = bg.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?\s*\)/i);
            if (m) {
                var a = m[4] !== undefined ? parseFloat(m[4]) : 1;
                if (a < 0.5) return -1;
                return { r: parseInt(m[1], 10), g: parseInt(m[2], 10), b: parseInt(m[3], 10) };
            }
            return null;
        }

        function scoreTikTokPill(el) {
            if (!el) return -100;
            var txtLower = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
            if (txtLower === 'all' || /^all\b/.test(txtLower) || txtLower.indexOf('+') !== -1 ||
                txtLower.indexOf('...') !== -1 || txtLower.indexOf('•••') !== -1 ||
                txtLower === 'x' || txtLower.indexOf('twitter') !== -1 ||
                txtLower.indexOf('instagram') !== -1 || txtLower.indexOf('telegram') !== -1 ||
                txtLower.indexOf('youtube') !== -1) {
                return -100;
            }

            var attrChunks = [];
            var colorChunks = [];
            var nodes = [el];
            var desc = el.querySelectorAll('*');
            for (var d = 0; d < desc.length; d++) nodes.push(desc[d]);

            var hasBlackIconSquare = false;
            var hasBlueHue = false;
            var hasWarmOrPinkGradient = false;
            var hasPureRed = false;
            var hasCurvedNotePath = false;
            var hasOnlyStraightXPath = false;
            var hasTtCyanOrPink = false;

            for (var n = 0; n < nodes.length; n++) {
                var nd = nodes[n];
                var attrs = nd.attributes;
                if (attrs) {
                    for (var a = 0; a < attrs.length; a++) {
                        var aname = (attrs[a].name || '').toLowerCase();
                        var aval = (attrs[a].value || '').toLowerCase();
                        if (aname === 'aria-label' || aname === 'title' || aname === 'href' ||
                            aname === 'alt' || aname === 'src' || aname === 'id' ||
                            aname === 'class' || aname.indexOf('data-') === 0) {
                            attrChunks.push(aval);
                        }
                        if (aname === 'stop-color' || aname === 'fill' || aname === 'stroke' || aname === 'style') {
                            colorChunks.push(aval);
                        }
                    }
                }
                if (nd !== el) {
                    try {
                        var cs = window.getComputedStyle(nd);
                        var nr = nd.getBoundingClientRect();
                        var isIconBox = nr.width >= 22 && nr.width <= 68 && nr.height >= 22 && nr.height <= 68 &&
                                        Math.abs(nr.width - nr.height) <= 12;
                        var rgb = parseLuminanceRgb(cs.backgroundColor);
                        if (rgb && typeof rgb === 'object') {
                            var lum = (rgb.r + rgb.g + rgb.b) / 3;
                            if (isIconBox && lum < 55) {
                                hasBlackIconSquare = true;
                            }
                            if (rgb.b > rgb.r + 35 && rgb.b > rgb.g + 12) {
                                hasBlueHue = true;
                            }
                            if (rgb.r > 195 && rgb.g < 45 && rgb.b < 45) {
                                hasPureRed = true;
                            }
                            if (rgb.r >= 200 && rgb.g >= 80 && rgb.b <= 115 && (rgb.r - rgb.b) >= 80) {
                                hasWarmOrPinkGradient = true;
                            }
                        }
                        var bgImg = (cs.backgroundImage || '').toLowerCase();
                        if (bgImg && bgImg !== 'none') {
                            colorChunks.push(bgImg);
                            if (bgImg.indexOf('gradient') !== -1) {
                                if (bgImg.indexOf('#2aabee') !== -1 || bgImg.indexOf('rgb(42') !== -1 || bgImg.indexOf('rgb(34') !== -1 || bgImg.indexOf('blue') !== -1) {
                                    hasBlueHue = true;
                                }
                                if (bgImg.indexOf('orange') !== -1 || bgImg.indexOf('pink') !== -1 || bgImg.indexOf('purple') !== -1 ||
                                    bgImg.indexOf('fd5949') !== -1 || bgImg.indexOf('d6249f') !== -1 || bgImg.indexOf('f09433') !== -1 ||
                                    bgImg.indexOf('e1306c') !== -1 || bgImg.indexOf('ff6') !== -1) {
                                    hasWarmOrPinkGradient = true;
                                }
                            }
                        }
                    } catch (e) {}
                }
            }

            var attrBlob = attrChunks.join(' ');
            var colorBlob = colorChunks.join(' ');

            // Hard disqualify competing networks
            if (attrBlob.indexOf('instagram') !== -1 || attrBlob.indexOf('insta') !== -1 ||
                attrBlob.indexOf('telegram') !== -1 || attrBlob.indexOf('youtube') !== -1 ||
                attrBlob.indexOf('twitter') !== -1 || attrBlob.indexOf('x.com') !== -1 ||
                attrBlob.indexOf('facebook') !== -1 || /\bvk\b/.test(attrBlob) ||
                attrBlob.indexOf('threads') !== -1 || attrBlob.indexOf('whatsapp') !== -1 ||
                attrBlob.indexOf('reddit') !== -1 || attrBlob.indexOf('discord') !== -1 ||
                attrBlob.indexOf('surfing') !== -1) {
                return -100;
            }
            if (colorBlob.indexOf('#2aabee') !== -1 || colorBlob.indexOf('#229ed9') !== -1 || colorBlob.indexOf('#0088cc') !== -1) {
                return -100;
            }
            if (colorBlob.indexOf('25f4ee') !== -1 || colorBlob.indexOf('69c9d0') !== -1 ||
                colorBlob.indexOf('fe2c55') !== -1 || colorBlob.indexOf('ee1d52') !== -1) {
                hasTtCyanOrPink = true;
            }

            var svgs = el.querySelectorAll('svg');
            for (var sv = 0; sv < svgs.length; sv++) {
                var svg = svgs[sv];
                var grads = svg.querySelectorAll('linearGradient, radialGradient');
                if (grads.length > 0 && !hasTtCyanOrPink) {
                    hasWarmOrPinkGradient = true;
                }
                var paths = svg.querySelectorAll('path');
                var hasAnyCurve = false;
                var totalPathLen = 0;
                var xLike = false;
                for (var pi = 0; pi < paths.length; pi++) {
                    var pd = paths[pi].getAttribute('d') || '';
                    totalPathLen += pd.length;
                    if (/[cqsaCQSA]/.test(pd)) hasAnyCurve = true;
                    // Classic Twitter/X logo path signatures
                    if (pd.indexOf('18.244 2.25') !== -1 || pd.indexOf('18.901 1.153') !== -1 ||
                        pd.indexOf('M18.244') !== -1 || pd.indexOf('M17.53') !== -1) {
                        xLike = true;
                    }
                    // Detect black rounded background inside SVG itself
                    var fill = (paths[pi].getAttribute('fill') || '').toLowerCase();
                    if (fill === '#000' || fill === '#000000' || fill === '#111' || fill === '#111111' || fill === 'black') {
                        hasBlackIconSquare = true;
                    }
                }
                var rects = svg.querySelectorAll('rect');
                for (var ri = 0; ri < rects.length; ri++) {
                    var rFill = (rects[ri].getAttribute('fill') || '').toLowerCase();
                    if (rFill === '#000' || rFill === '#000000' || rFill === '#111' || rFill === '#111111' || rFill === 'black') {
                        hasBlackIconSquare = true;
                    }
                }
                if (xLike) return -100;
                if (paths.length > 0 && hasAnyCurve && totalPathLen > 60) {
                    hasCurvedNotePath = true;
                } else if (paths.length > 0 && !hasAnyCurve) {
                    hasOnlyStraightXPath = true;
                }
            }

            if (hasOnlyStraightXPath && !hasCurvedNotePath) {
                return -100;
            }
            if ((hasBlueHue || hasPureRed || hasWarmOrPinkGradient) && attrBlob.indexOf('tiktok') === -1) {
                return -100;
            }

            var score = 0;
            if (attrBlob.indexOf('tiktok') !== -1 || attrBlob.indexOf('tik-tok') !== -1 || attrBlob.indexOf('tik_tok') !== -1) {
                score += 120;
            }
            if (hasTtCyanOrPink) {
                score += 60;
            }
            if (hasBlackIconSquare) {
                score += 50;
            }
            if (hasCurvedNotePath) {
                score += 45;
            }
            // Check <img> src/alt clues
            var imgs = el.querySelectorAll('img');
            for (var im = 0; im < imgs.length; im++) {
                var iSrc = ((imgs[im].getAttribute('src') || '') + ' ' + (imgs[im].getAttribute('alt') || '')).toLowerCase();
                if (iSrc.indexOf('tiktok') !== -1) score += 120;
            }
            return score;
        }

        function isTikTokHeaderCurrentlyActive() {
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            if (/TikTok[\s\r\n]+\d+\s+tasks?\s*[•·]\s*@/i.test(bodyText)) {
                return true;
            }
            if (/all networks[\s\r\n]+\d+\s+tasks?/i.test(bodyText)) {
                return false;
            }
            var hasTt = false;
            var hasOther = false;
            var headings = document.querySelectorAll('h1, h2, h3, div, span, p');
            for (var h = 0; h < headings.length; h++) {
                var hEl = headings[h];
                if (!isElVisible(hEl)) continue;
                var hr = hEl.getBoundingClientRect();
                if (hr.top < 40 || hr.top > 760) continue;
                var ht = (hEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (ht === 'tiktok' || /^tiktok\s+\d+\s+tasks?/.test(ht)) {
                    hasTt = true;
                } else if (/^(instagram|youtube|telegram|twitter|x|facebook|vk|threads|surfing)(\s+\d+\s+tasks?)?$/.test(ht) ||
                           /^(instagram|youtube|telegram|twitter|facebook|vk|threads|surfing)\s+\d+\s+tasks?\s*[•·]/.test(ht)) {
                    hasOther = true;
                }
            }
            if (hasTt && !hasOther) return true;
            if (hasOther) return false;

            var stripInfo = collectTtNetworkStripInfo();
            var ttPillDark = false;
            var otherPillDark = false;
            for (var p = 0; p < stripInfo.pills.length; p++) {
                var pill = stripInfo.pills[p];
                var sc = scoreTikTokPill(pill.el);
                if (pill.isDark) {
                    if (sc >= 45) ttPillDark = true;
                    else otherPillDark = true;
                }
            }
            if (!stripInfo.isAllDark && ttPillDark && !otherPillDark) return true;
            return false;
        }
    """

    val INSPECT_TT_MAIN_PAGE = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TT_TASK_FILTER_HELPER_JS
            $FIND_CONTINUE_BUTTON_HELPER_JS
            $TT_CATEGORY_STRIP_HELPER_JS

            var url = window.location.href || '';
            var path = window.location.pathname || '';
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = bodyText.toLowerCase();

            var isCaptcha = lower.indexOf('verify you are human') !== -1 ||
                            (lower.indexOf('cloudflare') !== -1 && lower.indexOf('checking your browser') !== -1) ||
                            !!document.querySelector('iframe[src*="challenges.cloudflare"], iframe[src*="hcaptcha"], iframe[src*="recaptcha"]');

            var hasTasksNav = false;
            var navCandidates = document.querySelectorAll('a, button, [role="button"], nav div');
            for (var i = 0; i < navCandidates.length; i++) {
                var el = navCandidates[i];
                if (!isElVisible(el)) continue;
                var nr = el.getBoundingClientRect();
                var t = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                var href = (el.getAttribute('href') || '').toLowerCase();
                if ((t === 'tasks' || (href.endsWith('/tasks') && t !== 'my tasks')) && nr.top > window.innerHeight * 0.72) {
                    hasTasksNav = true;
                    break;
                }
            }

            var hasPasswordInput = !!document.querySelector('input[type="password"]');
            var isLogin = !hasTasksNav && (
                path.indexOf('/login') !== -1 ||
                path.indexOf('/signin') !== -1 ||
                path.indexOf('/auth') !== -1 ||
                hasPasswordInput ||
                (lower.indexOf('sign in') !== -1 && lower.indexOf('$') === -1)
            );

            var balanceMatch = bodyText.match(/\$\s*[0-9]+(?:\.[0-9]+)?/);
            var balance = balanceMatch ? balanceMatch[0].replace(/\s+/g, '') : '';

            var isOnTasks = path.indexOf('/tasks') !== -1;
            var headerTaskCount = 0;
            var headerTtMatch = bodyText.match(/TikTok[\s\r\n]+(\d+)\s+tasks?\s*[•·]\s*@/i);
            if (headerTtMatch) headerTaskCount = parseInt(headerTtMatch[1], 10) || 0;
            var isTikTokSelected = isOnTasks && isTikTokHeaderCurrentlyActive();

            var modalState = 'none';
            var modalReward = '';
            var modalUsername = '';
            var modalTtUrl = '';
            var modalContainer = null;

            var buttons = document.querySelectorAll('button, [role="button"], a');
            var hasStart = false;
            var hasNext = false;
            var hasCheck = false;
            var actionBtn = null;
            for (var k = 0; k < buttons.length; k++) {
                var b = buttons[k];
                if (!isElVisible(b)) continue;
                var bt = (b.innerText || '').replace(/\s+/g, ' ').trim();
                var btl = bt.toLowerCase();
                if (/^start\b/.test(btl) && (bt.indexOf('$') !== -1 || btl === 'start' || btl === 'start task')) {
                    hasStart = true;
                    actionBtn = b;
                    var rm = bt.match(/\$[0-9]+(?:\.[0-9]+)?/);
                    if (rm) modalReward = rm[0];
                }
                if (btl.indexOf('next task') !== -1) {
                    hasNext = true;
                    if (!actionBtn) actionBtn = b;
                }
                if (btl.indexOf('check my follow') !== -1 || btl.indexOf('check my like') !== -1 || btl.indexOf('check my comment') !== -1) {
                    hasCheck = true;
                    if (!actionBtn) actionBtn = b;
                }
            }

            if (actionBtn) {
                var cur = actionBtn;
                for (var up = 0; up < 8 && cur && cur.parentElement && cur.parentElement !== document.body; up++) {
                    cur = cur.parentElement;
                    var cr = cur.getBoundingClientRect();
                    var isFullBackdrop = (cr.height >= window.innerHeight - 20 && cr.width >= window.innerWidth - 20);
                    var curLower = (cur.innerText || '').toLowerCase();
                    if (!isFullBackdrop && cr.height > 180 && cr.width > 240 && (
                        curLower.indexOf('follow on tiktok') !== -1 ||
                        curLower.indexOf('like on') !== -1 ||
                        curLower.indexOf('comment on') !== -1 ||
                        curLower.indexOf('custom comment') !== -1 ||
                        curLower.indexOf('repost on') !== -1
                    )) {
                        modalContainer = cur;
                    }
                }
                if (!modalContainer) modalContainer = actionBtn.parentElement;
            }
            if (!modalContainer) {
                var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], div, section');
                var bestModalArea = 99999999;
                for (var d = 0; d < dialogs.length; d++) {
                    var dlg = dialogs[d];
                    if (dlg === document.body || dlg === document.documentElement) continue;
                    if (!isElVisible(dlg)) continue;
                    var dr = dlg.getBoundingClientRect();
                    if (dr.width < 240 || dr.height < 180) continue;
                    var dt = (dlg.innerText || '').toLowerCase();
                    var isDialogAttr = dlg.getAttribute('role') === 'dialog' || dlg.getAttribute('aria-modal') === 'true';
                    if (!isDialogAttr && dt.indexOf('my tasks') !== -1 && dt.indexOf('wallet') !== -1) continue;
                    if (dt.indexOf('all places are taken') !== -1 ||
                        dt.indexOf('someone took the last place') !== -1 ||
                        dt.indexOf('your follows are being checked') !== -1 ||
                        dt.indexOf('we are checking the follows you have sent') !== -1 ||
                        dt.indexOf('you have another task in progress') !== -1 ||
                        dt.indexOf('then you can start this one') !== -1 ||
                        dt.indexOf('open that task') !== -1) {
                        var da = dr.width * dr.height;
                        if (da < bestModalArea) {
                            bestModalArea = da;
                            modalContainer = dlg;
                        }
                    }
                }
            }

            var modalText = modalContainer ? (modalContainer.innerText || '') : bodyText;
            var modalLower = modalText.toLowerCase();

            if (modalContainer && (modalLower.indexOf('your follows are being checked') !== -1 || modalLower.indexOf('we are checking the follows you have sent') !== -1)) {
                modalState = 'follows_checking';
            } else if (modalContainer && (
                modalLower.indexOf('you have another task in progress') !== -1 ||
                (modalLower.indexOf('or cancel it') !== -1 && modalLower.indexOf('then you can start this one') !== -1) ||
                (modalLower.indexOf('another task in progress') !== -1 && modalLower.indexOf('open that task') !== -1)
            )) {
                modalState = 'another_in_progress';
            } else if (modalContainer && (modalLower.indexOf('all places are taken') !== -1 || modalLower.indexOf('someone took the last place') !== -1 || (hasNext && modalLower.indexOf('places are taken') !== -1))) {
                modalState = 'all_taken';
            } else if (hasNext && (modalLower.indexOf('on review') !== -1 || modalLower.indexOf('completed') !== -1 || modalLower.indexOf('verified') !== -1 || !hasCheck)) {
                modalState = 'on_review';
            } else if (hasCheck || (modalContainer && modalLower.indexOf('in progress') !== -1)) {
                modalState = 'in_progress';
            } else if (hasStart) {
                modalState = 'start_ready';
            }

            if (modalState !== 'none') {
                var scopedText = modalText;
                var followHeaderIdx = scopedText.toLowerCase().indexOf('follow on tiktok');
                if (followHeaderIdx !== -1) {
                    scopedText = scopedText.substring(followHeaderIdx + 'follow on tiktok'.length);
                }
                var accountLabelIdx = scopedText.search(/\bACCOUNT\b/i);
                var headerSlice = accountLabelIdx !== -1 ? scopedText.substring(0, accountLabelIdx) : scopedText;
                var userMatch = headerSlice.match(/@[a-zA-Z0-9._]{2,40}/);
                if (!userMatch) userMatch = modalText.match(/@[a-zA-Z0-9._]{2,40}/);
                if (userMatch) modalUsername = userMatch[0];

                var linkScope = modalContainer || document;
                var links = linkScope.querySelectorAll('a[href*="tiktok"]');
                for (var m = 0; m < links.length; m++) {
                    var hrefVal = links[m].getAttribute('href') || '';
                    if (hrefVal.indexOf('tiktok') !== -1) {
                        modalTtUrl = hrefVal;
                        break;
                    }
                }
                if (!modalTtUrl) {
                    var ttTextMatch = modalText.match(/https?:\/\/(?:www\.|m\.)?tiktok\.com\/@?[a-zA-Z0-9._\/?=-]+/i);
                    if (ttTextMatch) modalTtUrl = ttTextMatch[0];
                }
                if (!modalReward) {
                    var rewMatch = modalText.match(/REWARD\s*(\$[0-9]+(?:\.[0-9]+)?)/i);
                    if (rewMatch) modalReward = rewMatch[1];
                }
            }

            var taskCount = 0;
            var skippedNonFollowCount = 0;
            var seenTops = [];
            var seenBadTops = [];
            var allEls = document.querySelectorAll('div, a, button, li, article');
            for (var j = 0; j < allEls.length; j++) {
                var row = allEls[j];
                if (!isElVisible(row)) continue;
                if (modalContainer && modalContainer.contains(row)) continue;
                if (row.closest && row.closest('[role="dialog"]')) continue;
                if (isInsideTaskBannerOrNotice(row)) continue;
                var rr = row.getBoundingClientRect();
                if (rr.width < 140 || rr.height < 32 || rr.height > 320) continue;
                var txt = (row.innerText || '').replace(/\s+/g, ' ').trim();
                if (isStrictTikTokFollowRow(row, txt)) {
                    var dup = false;
                    for (var s = 0; s < seenTops.length; s++) {
                        if (Math.abs(seenTops[s] - rr.top) < 12) { dup = true; break; }
                    }
                    if (!dup) { seenTops.push(rr.top); taskCount++; }
                } else if (isForbiddenTikTokTaskRow(row, txt)) {
                    var badDup = false;
                    for (var bs = 0; bs < seenBadTops.length; bs++) {
                        if (Math.abs(seenBadTops[bs] - rr.top) < 12) { badDup = true; break; }
                    }
                    if (!badDup) { seenBadTops.push(rr.top); skippedNonFollowCount++; }
                }
            }

            var isEndOfList = lower.indexOf('this is the end of the list') !== -1;
            var isTasksPaused = lower.indexOf('tasks are paused for a short time') !== -1 ||
                                lower.indexOf('new tasks are not given out right now') !== -1 ||
                                lower.indexOf('too many requests') !== -1;
            var isFollowsChecking = lower.indexOf('your follows are being checked') !== -1 ||
                                    lower.indexOf('we are checking the follows you have sent') !== -1;

            if (modalState === 'none' &&
                (lower.indexOf('you have another task in progress') !== -1 ||
                 lower.indexOf('open that task') !== -1)) {
                var visNodes = document.querySelectorAll('[role="dialog"], [aria-modal="true"], div, section, p');
                for (var vn = 0; vn < visNodes.length; vn++) {
                    var vEl = visNodes[vn];
                    if (!isElVisible(vEl)) continue;
                    var vt = (vEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (vt && vt.length <= 900 && (vt.indexOf('you have another task in progress') !== -1 || vt.indexOf('open that task') !== -1)) {
                        modalState = 'another_in_progress';
                        break;
                    }
                }
            }

            var hasTaskInProgressBanner = (isOnTasks && modalState === 'none') ? !!findContinueButton(false) : false;

            var isForbiddenTask = (modalState === 'start_ready' || modalState === 'in_progress') && (
                !STRICT_TT_FOLLOW_WHITELIST_RE.test(modalText) ||
                isForbiddenTtModalText(modalText) ||
                ((modalLower.indexOf('like on') !== -1 || modalLower.indexOf('comment on') !== -1 || modalLower.indexOf('custom comment') !== -1) &&
                    modalLower.indexOf('follow on') === -1)
            );

            return JSON.stringify({
                url: url,
                isLogin: isLogin,
                isCaptcha: isCaptcha,
                isTasksPaused: isTasksPaused,
                isFollowsChecking: isFollowsChecking,
                hasTaskInProgressBanner: hasTaskInProgressBanner,
                balance: balance,
                isOnTasks: isOnTasks,
                hasTasksNav: hasTasksNav,
                isTikTokSelected: isTikTokSelected,
                headerTaskCount: headerTaskCount,
                taskCount: taskCount,
                skippedNonFollowCount: skippedNonFollowCount,
                isEndOfList: isEndOfList,
                modalState: modalState,
                isForbiddenTask: isForbiddenTask,
                modalReward: modalReward,
                modalUsername: modalUsername,
                modalTtUrl: modalTtUrl
            });
        })();
    """.trimIndent()

    fun findTikTokCategoryCoordsScript(wrongIndicesJson: String = "[]"): String = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TT_CATEGORY_STRIP_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-tt-card="1"]');
            for (var pc = 0; pc < prev.length; pc++) prev[pc].removeAttribute('data-pr-tt-card');

            if (isTikTokHeaderCurrentlyActive()) {
                return JSON.stringify({
                    found: false, alreadySelected: true, scrolled: false,
                    matchedIndex: -1, totalPills: 0, score: 120,
                    x: 0, y: 0, width: 0, height: 0,
                    innerWidth: window.innerWidth, innerHeight: window.innerHeight
                });
            }

            var excluded = {};
            var wrongList = $wrongIndicesJson;
            if (wrongList && wrongList.length) {
                for (var w = 0; w < wrongList.length; w++) excluded[wrongList[w]] = true;
            }

            var stripInfo = collectTtNetworkStripInfo();
            var pills = stripInfo.pills;
            var bestIdx = -1;
            var bestStripIdx = -1;
            var bestScore = -9999;
            for (var i = 0; i < pills.length; i++) {
                if (excluded[pills[i].stripIndex]) continue;
                var sc = scoreTikTokPill(pills[i].el);
                if (sc > bestScore) {
                    bestScore = sc;
                    bestIdx = i;
                    bestStripIdx = pills[i].stripIndex;
                }
            }

            if (bestIdx >= 0 && bestScore >= 45) {
                var targetEl = pills[bestIdx].el;
                targetEl.setAttribute('data-pr-tt-card', '1');
                var didScroll = false;
                var rawRect = targetEl.getBoundingClientRect();
                if (rawRect.top < 50 || rawRect.bottom > window.innerHeight * 0.85) {
                    try { targetEl.scrollIntoView({ behavior: 'instant', block: 'center' }); didScroll = true; } catch (e) {}
                }
                var target = targetEl.getBoundingClientRect();
                return JSON.stringify({
                    found: true, alreadySelected: false, scrolled: didScroll,
                    matchedIndex: bestStripIdx, totalPills: pills.length, score: bestScore,
                    x: target.left + target.width / 2, y: target.top + target.height / 2,
                    width: target.width, height: target.height,
                    innerWidth: window.innerWidth, innerHeight: window.innerHeight
                });
            }

            return JSON.stringify({
                found: false, alreadySelected: false, scrolled: false,
                matchedIndex: bestStripIdx, totalPills: pills.length, score: bestScore,
                x: 0, y: 0, width: 0, height: 0,
                innerWidth: window.innerWidth, innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    fun scrollToFirstTikTokFollowTaskScript(skippedUsernamesJson: String = "[]"): String = """
        (function() {
            $VISIBILITY_HELPER_JS
            $TT_TASK_FILTER_HELPER_JS
            $FIND_CONTINUE_BUTTON_HELPER_JS

            var prev = document.querySelectorAll('[data-pr-tt-follow="1"]');
            for (var p = 0; p < prev.length; p++) prev[p].removeAttribute('data-pr-tt-follow');

            var skipped = {};
            try {
                var list = $skippedUsernamesJson;
                if (list && list.length) {
                    for (var k = 0; k < list.length; k++) skipped[String(list[k]).toLowerCase()] = true;
                }
            } catch (e) {}

            var allEls = document.querySelectorAll('div, a, button, li, article');
            var candidates = [];
            var skippedNonFollowRows = 0;
            var allSkipped = false;
            var seenTops = [];

            for (var i = 0; i < allEls.length; i++) {
                var el = allEls[i];
                if (!isElVisible(el)) continue;
                if (el.closest && el.closest('[role="dialog"]')) continue;
                if (isInsideTaskBannerOrNotice(el)) continue;
                var r = el.getBoundingClientRect();
                if (r.width < 140 || r.height < 36 || r.height > 260) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                if (isStrictTikTokFollowRow(el, txt)) {
                    var handleMatch = txt.match(/@[a-zA-Z0-9._]{2,40}/);
                    var handle = handleMatch ? handleMatch[0].toLowerCase() : '';
                    if (handle && skipped[handle]) {
                        allSkipped = true;
                        continue;
                    }
                    candidates.push({ el: el, top: r.top, area: r.width * r.height, txt: txt });
                } else if (isForbiddenTikTokTaskRow(el, txt)) {
                    var bDup = false;
                    for (var s = 0; s < seenTops.length; s++) {
                        if (Math.abs(seenTops[s] - r.top) < 12) { bDup = true; break; }
                    }
                    if (!bDup) { seenTops.push(r.top); skippedNonFollowRows++; }
                }
            }

            if (candidates.length === 0) {
                return JSON.stringify({ found: false, allSkipped: allSkipped, skippedNonFollowRows: skippedNonFollowRows });
            }

            candidates.sort(function(a, b) {
                if (Math.abs(a.top - b.top) > 20) return a.top - b.top;
                return a.area - b.area;
            });

            var best = candidates[0].el;
            best.setAttribute('data-pr-tt-follow', '1');
            try { best.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (e) {}
            return JSON.stringify({
                found: true,
                allSkipped: false,
                skippedNonFollowRows: skippedNonFollowRows,
                text: candidates[0].txt
            });
        })();
    """.trimIndent()

    val MEASURE_FIRST_TT_FOLLOW_TASK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var el = document.querySelector('[data-pr-tt-follow="1"]');
            if (!el || !isElVisible(el)) {
                return JSON.stringify({ found: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight, text: '' });
            }
            var r = el.getBoundingClientRect();
            return JSON.stringify({
                found: r.width > 0 && r.height > 0,
                x: r.left + r.width / 2,
                y: r.top + r.height / 2,
                width: r.width,
                height: r.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight,
                text: (el.innerText || '').replace(/\s+/g, ' ').trim()
            });
        })();
    """.trimIndent()

    val CLICK_TT_FOLLOW_TASK_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var el = document.querySelector('[data-pr-tt-follow="1"]');
            if (el && isElVisible(el)) {
                el.click();
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    // Tap "www.tiktok.co..." link card strictly at 35%–40% from left edge (avoids Copy icon on far right!)
    val FIND_TT_PROFILE_LINK_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-tt-link="1"]');
            for (var p = 0; p < prev.length; p++) prev[p].removeAttribute('data-pr-tt-link');

            var nodes = document.querySelectorAll('a[href*="tiktok"], button, [role="button"], div, span');
            var best = null;
            var bestScore = -999999;
            for (var i = 0; i < nodes.length; i++) {
                var el = nodes[i];
                if (!isElVisible(el)) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                var href = (el.getAttribute && (el.getAttribute('href') || '').toLowerCase()) || '';
                var matchesLink = txt.indexOf('www.tiktok.') !== -1 || txt.indexOf('tiktok.co') !== -1 || href.indexOf('tiktok.com') !== -1;
                if (!matchesLink) continue;
                var r = el.getBoundingClientRect();
                if (r.width < 90 || r.height < 22 || r.height > 96) continue;
                if (txt.length > 90) continue;
                var sc = (href.indexOf('tiktok.com') !== -1 ? 50000 : 0) + (txt.indexOf('www.tiktok') !== -1 ? 20000 : 0) - Math.abs(r.height - 46) * 100 - r.width;
                if (r.width >= 160 && sc > bestScore) {
                    bestScore = sc;
                    best = el;
                } else if (!best && sc > bestScore) {
                    bestScore = sc;
                    best = el;
                }
            }
            if (!best) {
                return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight, href: '' });
            }
            best.setAttribute('data-pr-tt-link', '1');
            var br = best.getBoundingClientRect();
            var didScroll = false;
            if (br.top < 10 || br.bottom > window.innerHeight - 10) {
                best.scrollIntoView({ behavior: 'instant', block: 'center' });
                didScroll = true;
            }
            var nr = best.getBoundingClientRect();
            var extractedHref = (best.getAttribute && best.getAttribute('href')) || '';
            // Aim at 37% from left edge (strictly inside 35%–40%, far away from Copy button on the right)
            return JSON.stringify({
                found: true,
                scrolled: didScroll,
                x: nr.left + nr.width * 0.37,
                y: nr.top + nr.height / 2,
                width: nr.width * 0.40,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight,
                href: extractedHref
            });
        })();
    """.trimIndent()

    val INSPECT_TIKTOK_PROFILE = """
        (function() {
            $VISIBILITY_HELPER_JS
            var url = window.location.href || '';
            var path = window.location.pathname || '';
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = bodyText.toLowerCase();

            var isLogin = path.indexOf('/login') !== -1 ||
                          !!document.querySelector('input[type="password"], input[name="username"]') ||
                          (lower.indexOf('log in to tiktok') !== -1 && (lower.indexOf('use phone') !== -1 || lower.indexOf('continue with google') !== -1));

            var isRateLimited = lower.indexOf('verify to continue') !== -1 ||
                                lower.indexOf('drag the puzzle') !== -1 ||
                                lower.indexOf('maximum number of attempts') !== -1 ||
                                lower.indexOf('too many attempts') !== -1 ||
                                lower.indexOf('try again later') !== -1 ||
                                !!document.querySelector('[id*="captcha"], [class*="captcha_verify"]');

            var isUnavailable = lower.indexOf("couldn't find this account") !== -1 ||
                                lower.indexOf('couldn\u2019t find this account') !== -1 ||
                                lower.indexOf('account is banned') !== -1 ||
                                lower.indexOf('user not found') !== -1 ||
                                lower.indexOf('page not available') !== -1;

            var popupType = 'none';
            if (lower.indexOf('on tiktok lite') !== -1 ||
                lower.indexOf('follow creators and watch them on the app') !== -1 ||
                lower.indexOf('open tiktok lite') !== -1) {
                popupType = 'tiktok_lite';
            } else if (lower.indexOf('is on tiktok') !== -1 ||
                       lower.indexOf('discover more trending creators on the app') !== -1) {
                popupType = 'is_on_tiktok';
            }

            var followState = 'loading';
            var bx = 0;
            var by = 0;

            function evaluateFollowBtn(btn) {
                if (!btn || !isElVisible(btn)) return null;
                var r = btn.getBoundingClientRect();
                if (r.width < 48 || r.height < 24 || r.top < 0 || r.top > window.innerHeight * 0.72) return null;
                var t = (btn.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t.indexOf('open app') !== -1 || t.indexOf('open tiktok') !== -1 || t.indexOf('tiktok lite') !== -1 || t.indexOf('watch on tiktok') !== -1) {
                    return null;
                }
                if (t === 'follow' || t === 'follow back') {
                    return { state: 'follow', x: r.left + r.width / 2, y: r.top + r.height / 2 };
                }
                if (t === 'following' || t === 'friends' || t === 'requested') {
                    return { state: 'following', x: r.left + r.width / 2, y: r.top + r.height / 2 };
                }
                return null;
            }

            // Priority 1: Official TikTok follow button attribute
            var e2eBtn = document.querySelector('button[data-e2e="follow-button"]');
            var p1 = evaluateFollowBtn(e2eBtn);
            if (p1) {
                followState = p1.state;
                bx = p1.x;
                by = p1.y;
            } else {
                // Priority 2: Upper profile header button strictly === "follow" or "follow back"
                var btns = document.querySelectorAll('button, [role="button"]');
                for (var i = 0; i < btns.length; i++) {
                    var res = evaluateFollowBtn(btns[i]);
                    if (res) {
                        if (res.state === 'follow') {
                            followState = 'follow';
                            bx = res.x;
                            by = res.y;
                            break;
                        } else if (followState === 'loading') {
                            followState = 'following';
                        }
                    }
                }
            }

            return JSON.stringify({
                url: url,
                isLogin: isLogin,
                isRateLimited: isRateLimited,
                isUnavailable: isUnavailable,
                popupType: popupType,
                followState: followState,
                x: bx,
                y: by
            });
        })();
    """.trimIndent()

    // Strictly dismisses "... is on TikTok" ("Not now") and "Join ... on TikTok Lite" (top-right ×)
    // NEVER taps "Open TikTok", "Open TikTok Lite", "Open app", or "Watch on TikTok Lite"
    val FIND_TIKTOK_POPUP_DISMISS_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-tt-popup-dismiss="1"]');
            for (var pc = 0; pc < prev.length; pc++) prev[pc].removeAttribute('data-pr-tt-popup-dismiss');

            var bodyLower = ((document.body && document.body.innerText) ? document.body.innerText : '').toLowerCase();
            var isLiteModal = bodyLower.indexOf('on tiktok lite') !== -1 ||
                bodyLower.indexOf('follow creators and watch them on the app') !== -1 ||
                bodyLower.indexOf('open tiktok lite') !== -1;
            var isOnTikTokModal = bodyLower.indexOf('is on tiktok') !== -1 ||
                bodyLower.indexOf('discover more trending creators on the app') !== -1;

            if (!isLiteModal && !isOnTikTokModal) {
                return JSON.stringify({ found: false, type: 'none', method: 'none', x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }

            function isForbiddenOpenText(txt) {
                if (!txt) return false;
                var l = txt.toLowerCase();
                return l.indexOf('open tiktok') !== -1 ||
                    l.indexOf('open app') !== -1 ||
                    l.indexOf('watch on tiktok') !== -1 ||
                    l.indexOf('download') !== -1 ||
                    l.indexOf('get app') !== -1;
            }

            function findModalCard(keywordList) {
                var nodes = document.querySelectorAll('[role="dialog"], [aria-modal="true"], div, section');
                var best = null;
                var bestArea = 99999999;
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    if (el === document.body || el === document.documentElement) continue;
                    if (!isElVisible(el)) continue;
                    var r = el.getBoundingClientRect();
                    if (r.width < 200 || r.height < 130) continue;
                    if (r.width >= window.innerWidth - 4 && r.height >= window.innerHeight - 24) continue;
                    var txt = (el.innerText || '').toLowerCase();
                    if (!txt || txt.length > 900) continue;
                    var matched = false;
                    for (var k = 0; k < keywordList.length; k++) {
                        if (txt.indexOf(keywordList[k]) !== -1) { matched = true; break; }
                    }
                    if (!matched) continue;
                    var area = r.width * r.height;
                    if (area < bestArea) {
                        bestArea = area;
                        best = el;
                    }
                }
                return best;
            }

            function findTopRightCloseButton(modalEl) {
                if (!modalEl) return null;
                var mr = modalEl.getBoundingClientRect();
                var els = modalEl.querySelectorAll('button, [role="button"], a, div, span, svg');
                var best = null;
                var bestScore = -999999;
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    if (!isElVisible(el)) continue;
                    var r = el.getBoundingClientRect();
                    var tag = (el.tagName || '').toLowerCase();
                    var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                    var txtL = txt.toLowerCase();
                    if (isForbiddenOpenText(txtL)) continue;
                    if (txtL === 'not now') continue;
                    if (r.top < mr.top - 12 || r.top >= mr.top + 110) continue;
                    if (r.left <= mr.left + mr.width * 0.65) continue;

                    var aria = ((el.getAttribute && (el.getAttribute('aria-label') || '')) || '').toLowerCase();
                    var cls = (el.className && typeof el.className === 'string') ? el.className.toLowerCase() : ((el.className && el.className.baseVal) ? String(el.className.baseVal).toLowerCase() : '');
                    var isCrossText = txt === '×' || txt === '✕' || txt === '✖' || txtL === 'x';
                    var isCloseMeta = aria.indexOf('close') !== -1 || aria.indexOf('dismiss') !== -1 || cls.indexOf('close') !== -1;
                    var isSizedIcon = r.width >= 16 && r.width <= 70 && r.height >= 16 && r.height <= 70;
                    var isTargetBox = r.width >= 24 && r.width <= 70 && r.height >= 24 && r.height <= 70;
                    var hasSvg = tag === 'svg' || (el.querySelector && !!el.querySelector('svg'));
                    if (!isCrossText && !isCloseMeta && !(hasSvg && isSizedIcon)) continue;
                    if (txtL.length > 2 && !isCloseMeta) continue;

                    // Prefer clickable parent in 24–70px range if matched raw <svg>
                    var pick = el;
                    if (tag === 'svg' && el.parentElement && modalEl.contains(el.parentElement)) {
                        var pr = el.parentElement.getBoundingClientRect();
                        if (pr.width >= 24 && pr.width <= 70 && pr.height >= 24 && pr.height <= 70) {
                            pick = el.parentElement;
                        }
                    }
                    var pr2 = pick.getBoundingClientRect();
                    var score = (isCloseMeta ? 50000 : 0) +
                        (isCrossText ? 40000 : 0) +
                        (isTargetBox ? 20000 : 0) +
                        ((pick.tagName || '').toLowerCase() === 'button' || (pick.getAttribute && pick.getAttribute('role') === 'button') ? 10000 : 0) +
                        (pr2.right - mr.left) - Math.abs(pr2.top - mr.top) * 20;
                    if (score > bestScore) {
                        bestScore = score;
                        best = pick;
                    }
                }
                return best;
            }

            function packResult(el, type, method) {
                el.setAttribute('data-pr-tt-popup-dismiss', '1');
                var r = el.getBoundingClientRect();
                return JSON.stringify({
                    found: r.width > 0 && r.height > 0,
                    type: type,
                    method: method,
                    x: r.left + r.width / 2,
                    y: r.top + r.height / 2,
                    width: r.width,
                    height: r.height,
                    innerWidth: window.innerWidth,
                    innerHeight: window.innerHeight
                });
            }

            // 1) "... is on TikTok" Popup -> strictly click "Not now" (fallback: top-right ×)
            if (isOnTikTokModal) {
                var onTtModal = findModalCard(['is on tiktok', 'discover more trending creators on the app']);
                var scope = onTtModal || document;
                var candidates = scope.querySelectorAll('button, [role="button"], div, span, a');
                var bestNotNow = null;
                var bestNotNowScore = -999999;
                for (var j = 0; j < candidates.length; j++) {
                    var c = candidates[j];
                    if (!isElVisible(c)) continue;
                    var ct = (c.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (ct !== 'not now') continue;
                    var cr = c.getBoundingClientRect();
                    if (cr.width < 40 || cr.height < 22 || cr.height > 80) continue;
                    var cTag = (c.tagName || '').toLowerCase();
                    var cRole = ((c.getAttribute && c.getAttribute('role')) || '').toLowerCase();
                    var sc = (cTag === 'button' || cRole === 'button' ? 50000 : 0) + Math.min(cr.width * cr.height, 25000);
                    if (sc > bestNotNowScore) {
                        bestNotNowScore = sc;
                        bestNotNow = c;
                    }
                }
                if (bestNotNow) {
                    return packResult(bestNotNow, 'is_on_tiktok', 'not_now');
                }
                var onTtClose = findTopRightCloseButton(onTtModal);
                if (onTtClose) {
                    return packResult(onTtClose, 'is_on_tiktok', 'close_x');
                }
            }

            // 2) "Join ... on TikTok Lite" Popup -> strictly click top-right × close button
            if (isLiteModal) {
                var liteModal = findModalCard(['on tiktok lite', 'follow creators and watch them on the app', 'open tiktok lite']);
                var liteClose = findTopRightCloseButton(liteModal);
                if (liteClose) {
                    return packResult(liteClose, 'tiktok_lite', 'close_x');
                }
            }

            return JSON.stringify({ found: false, type: isLiteModal ? 'tiktok_lite' : 'is_on_tiktok', method: 'none', x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val CLICK_TIKTOK_POPUP_DISMISS_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var el = document.querySelector('[data-pr-tt-popup-dismiss="1"]');
            if (el && isElVisible(el)) {
                var txtL = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txtL.indexOf('open tiktok') === -1 && txtL.indexOf('open app') === -1 && txtL.indexOf('watch on tiktok') === -1) {
                    el.click();
                    return 'clicked';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()

    val FIND_TIKTOK_FOLLOW_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            function pack(btn) {
                if (!btn || !isElVisible(btn)) return null;
                var r = btn.getBoundingClientRect();
                if (r.width < 48 || r.height < 24 || r.top < 0 || r.top > window.innerHeight * 0.72) return null;
                var t = (btn.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t.indexOf('open app') !== -1 || t.indexOf('open tiktok') !== -1 || t.indexOf('tiktok lite') !== -1 || t.indexOf('watch on tiktok') !== -1) return null;
                if (t !== 'follow' && t !== 'follow back') return null;
                var didScroll = false;
                if (r.top < 15 || r.bottom > window.innerHeight - 15) {
                    btn.scrollIntoView({ behavior: 'instant', block: 'center' });
                    didScroll = true;
                }
                var nr = btn.getBoundingClientRect();
                return JSON.stringify({
                    found: true, scrolled: didScroll,
                    x: nr.left + nr.width / 2, y: nr.top + nr.height / 2,
                    width: nr.width, height: nr.height,
                    innerWidth: window.innerWidth, innerHeight: window.innerHeight
                });
            }
            var e2e = document.querySelector('button[data-e2e="follow-button"]');
            var r1 = pack(e2e);
            if (r1) return r1;

            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var r2 = pack(btns[i]);
                if (r2) return r2;
            }
            return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val FALLBACK_CLICK_TIKTOK_FOLLOW = """
        (function() {
            $VISIBILITY_HELPER_JS
            function tryClick(btn) {
                if (!btn || !isElVisible(btn)) return false;
                var r = btn.getBoundingClientRect();
                if (r.width < 48 || r.height < 24 || r.top < 0 || r.top > window.innerHeight * 0.72) return false;
                var t = (btn.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t.indexOf('open app') !== -1 || t.indexOf('open tiktok') !== -1 || t.indexOf('tiktok lite') !== -1 || t.indexOf('watch on tiktok') !== -1) return false;
                if (t === 'follow' || t === 'follow back') {
                    btn.click();
                    return true;
                }
                return false;
            }
            if (tryClick(document.querySelector('button[data-e2e="follow-button"]'))) return 'clicked';
            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                if (tryClick(btns[i])) return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    val CLICK_CHECK_FOLLOW_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"], a');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t.indexOf('check my follow') !== -1) {
                    b.click();
                    return 'clicked';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()
}
