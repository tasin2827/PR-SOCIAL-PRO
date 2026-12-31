package com.example.automation

import org.json.JSONArray
import org.json.JSONObject

object FamsUpJsScripts {

    private const val SCROLL_HELPER_JS = """
        function scrollElCenter(el) {
            if (!el) return;
            try { el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' }); } catch (e) {}
            var p = el.parentElement;
            while (p && p !== document.body && p !== document.documentElement) {
                try {
                    var st = window.getComputedStyle(p);
                    if ((st.overflowY === 'auto' || st.overflowY === 'scroll') && p.scrollHeight > p.clientHeight + 8) {
                        var er = el.getBoundingClientRect();
                        var pr = p.getBoundingClientRect();
                        var targetTop = p.scrollTop + (er.top - pr.top) - (pr.height / 2) + (er.height / 2);
                        p.scrollTop = Math.max(0, targetTop);
                    }
                } catch (e) {}
                p = p.parentElement;
            }
        }
        function isVisibleEl(el) {
            if (!el) return false;
            try {
                var r = el.getBoundingClientRect();
                if (r.width < 6 || r.height < 6) return false;
                var st = window.getComputedStyle(el);
                if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) return false;
                return true;
            } catch (e) { return false; }
        }
        function rectPayload(el, extra) {
            scrollElCenter(el);
            var r = el.getBoundingClientRect();
            var obj = extra || {};
            obj.found = true;
            obj.x = r.left + r.width / 2;
            obj.y = r.top + r.height / 2;
            obj.width = r.width;
            obj.height = r.height;
            obj.innerWidth = window.innerWidth || document.documentElement.clientWidth || 360;
            obj.innerHeight = window.innerHeight || document.documentElement.clientHeight || 800;
            return obj;
        }
    """

    fun inspectFamsUpPageJs(): String = """
        (function() {
            var url = window.location.href || '';
            var path = window.location.pathname || '';
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = bodyText.toLowerCase();

            var isLogin = path.indexOf('/login') !== -1 ||
                path.indexOf('/signin') !== -1 ||
                path.indexOf('/register') !== -1 ||
                path.indexOf('/auth') !== -1 ||
                (!!document.querySelector('input[type="password"]') && lower.indexOf('available tasks') === -1 && lower.indexOf('suggested tasks') === -1);

            var hasWarningModal = lower.indexOf('before you start this task') !== -1 ||
                lower.indexOf('i understand, continue') !== -1;

            var hasPerformModal = lower.indexOf('perform task') !== -1 ||
                (lower.indexOf('task link') !== -1 && lower.indexOf('cancel task') !== -1);

            var isOnTasks = path.indexOf('/tasks') !== -1 ||
                lower.indexOf('available tasks') !== -1;

            var isHome = !isOnTasks && (lower.indexOf('suggested tasks') !== -1 || lower.indexOf('view more') !== -1);

            var submitSuccess = lower.indexOf('proof submitted') !== -1 ||
                lower.indexOf('successfully submitted') !== -1 ||
                lower.indexOf('task submitted') !== -1 ||
                lower.indexOf('submitted for verification') !== -1;

            var balance = '';
            var moneyMatch = bodyText.match(/(?:₦|\$|Balance\s*[:\-]?\s*[₦\$]?)\s*([0-9][0-9,]*(?:\.[0-9]+)?)/i);
            if (moneyMatch) {
                balance = moneyMatch[0].trim();
            }

            return JSON.stringify({
                url: url,
                isLogin: isLogin,
                isHome: isHome,
                isOnTasks: isOnTasks,
                hasWarningModal: hasWarningModal,
                hasPerformModal: hasPerformModal,
                submitSuccess: submitSuccess,
                balance: balance
            });
        })();
    """.trimIndent()

    fun clickViewMoreOnHomeJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var candidates = document.querySelectorAll('a, button, [role="button"]');
            for (var i = 0; i < candidates.length; i++) {
                var el = candidates[i];
                if (!isVisibleEl(el)) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt.indexOf('view more') !== -1 || txt === 'tasks' || (el.tagName === 'A' && (el.getAttribute('href') || '').indexOf('/tasks') !== -1)) {
                    return JSON.stringify(rectPayload(el, { text: txt }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun findAvailableFamsUpTaskJs(
        igEnabled: Boolean,
        ytEnabled: Boolean,
        xEnabled: Boolean,
        skippedCardKeys: List<String>
    ): String {
        val skippedJson = JSONArray(skippedCardKeys).toString()
        return """
            (function() {
                $SCROLL_HELPER_JS
                var igOn = $igEnabled;
                var ytOn = $ytEnabled;
                var xOn = $xEnabled;
                var skipped = $skippedJson;

                var startButtons = [];
                var els = document.querySelectorAll('button, a, [role="button"]');
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    if (!isVisibleEl(el)) continue;
                    var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (txt === 'start task' || txt === 'start' || txt === 'continue task') {
                        startButtons.push(el);
                    }
                }

                for (var j = 0; j < startButtons.length; j++) {
                    var btn = startButtons[j];
                    var card = btn.closest('article, section, li, div');
                    var depth = 0;
                    while (card && depth < 6) {
                        var cardTxt = (card.innerText || '').replace(/\s+/g, ' ').trim();
                        if (cardTxt.length > 20 && cardTxt.toLowerCase().indexOf('earn') !== -1) break;
                        card = card.parentElement;
                        depth++;
                    }
                    var ct = card ? (card.innerText || '').replace(/\s+/g, ' ').trim() : '';
                    var lower = ct.toLowerCase();

                    var platform = '';
                    if (lower.indexOf('instagram') !== -1) {
                        platform = 'IG';
                    } else if (lower.indexOf('youtube') !== -1) {
                        platform = 'YT';
                    } else if (lower.indexOf('x •') !== -1 || lower.indexOf('x•') !== -1 || lower.indexOf('twitter') !== -1 || /(^|\s)x(\s|$)/.test(lower)) {
                        platform = 'X';
                    }

                    if (!platform) continue;
                    if (platform === 'IG' && !igOn) continue;
                    if (platform === 'YT' && !ytOn) continue;
                    if (platform === 'X' && !xOn) continue;

                    // Keep supported task types: Follow/Subscribe/Like
                    var isFollow = lower.indexOf('follow') !== -1;
                    var isSubOrLike = lower.indexOf('subscribe') !== -1 || lower.indexOf('like') !== -1;
                    if (platform === 'IG' && !isFollow) continue;
                    if (platform === 'X' && !isFollow) continue;
                    if (platform === 'YT' && !isSubOrLike) continue;

                    var cardKey = platform + '|' + ct.substring(0, 80);
                    if (skipped.indexOf(cardKey) !== -1) continue;

                    return JSON.stringify(rectPayload(btn, {
                        platform: platform,
                        taskType: ct.substring(0, 80),
                        cardKey: cardKey
                    }));
                }
                return JSON.stringify({ found: false, startBtnCount: startButtons.length });
            })();
        """.trimIndent()
    }

    fun findWarningContinueBtnJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"], a');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isVisibleEl(b)) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt.indexOf('understand, continue') !== -1 || txt === 'continue' || txt === 'i understand') {
                    return JSON.stringify(rectPayload(b, { text: txt }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun extractModalInfoAndOpenJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var modal = document.querySelector('[role="dialog"], [aria-modal="true"]') || document.body;
            var modalText = (modal && modal.innerText) ? modal.innerText : '';
            var lower = modalText.toLowerCase();
            var modalOpen = lower.indexOf('perform task') !== -1 || lower.indexOf('task link') !== -1 || lower.indexOf('cancel task') !== -1;
            if (!modalOpen) {
                return JSON.stringify({ modalOpen: false });
            }

            var taskLink = '';
            var channelHandle = '';
            var inputs = modal.querySelectorAll('input, textarea');
            for (var i = 0; i < inputs.length; i++) {
                var val = (inputs[i].value || '').trim();
                if (!val) continue;
                if (val.indexOf('http://') === 0 || val.indexOf('https://') === 0) {
                    taskLink = val;
                } else if (val.indexOf('@') === 0 || /^@?[A-Za-z0-9._-]{2,60}$/.test(val)) {
                    if (val.indexOf('x.com') === -1 && val.indexOf('instagram.com') === -1 && val.indexOf('youtube.com') === -1) {
                        channelHandle = val.indexOf('@') === 0 ? val : ('@' + val);
                    }
                }
            }

            if (!channelHandle) {
                var handleMatch = modalText.match(/@[A-Za-z0-9._-]{2,50}/);
                if (handleMatch) channelHandle = handleMatch[0];
            }

            var fileInputs = modal.querySelectorAll('input[type="file"]');
            var slotsExpected = (lower.indexOf('screenshot 1') !== -1 && lower.indexOf('screenshot 2') !== -1) || fileInputs.length >= 2 ? 2 : 1;

            var openBtn = null;
            var clickables = modal.querySelectorAll('button, a, [role="button"]');
            for (var k = 0; k < clickables.length; k++) {
                var el = clickables[k];
                if (!isVisibleEl(el)) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'open' || txt.indexOf('open link') !== -1) {
                    openBtn = el;
                    if (!taskLink && el.tagName === 'A' && el.href) {
                        taskLink = el.href;
                    }
                    break;
                }
            }

            if (openBtn) {
                return JSON.stringify(rectPayload(openBtn, {
                    modalOpen: true,
                    taskLink: taskLink,
                    channelHandle: channelHandle,
                    slotsExpected: slotsExpected,
                    hasOpenBtn: true
                }));
            }

            return JSON.stringify({
                modalOpen: true,
                taskLink: taskLink,
                channelHandle: channelHandle,
                slotsExpected: slotsExpected,
                hasOpenBtn: false
            });
        })();
    """.trimIndent()

    fun findUploadSlotJs(slotIndex: Int): String = """
        (function() {
            $SCROLL_HELPER_JS
            var modal = document.querySelector('[role="dialog"], [aria-modal="true"]') || document.body;
            var fileInputs = modal.querySelectorAll('input[type="file"]');

            // Try matching dropzone labels explicitly first
            var slotLabel = $slotIndex === 1 ? 'screenshot 2' : 'screenshot 1';
            var targets = [];
            var allEls = modal.querySelectorAll('label, div, button');
            for (var i = 0; i < allEls.length; i++) {
                var el = allEls[i];
                var t = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t.length === 0 || t.length > 140) continue;
                if (t.indexOf('upload screenshot') !== -1 || t.indexOf('tap or drop') !== -1 || t.indexOf('drag image here') !== -1 || t.indexOf('to replace') !== -1) {
                    if (isVisibleEl(el)) {
                        var rect = el.getBoundingClientRect();
                        if (rect.width >= 90 && rect.height >= 60) {
                            targets.push(el);
                        }
                    }
                }
            }

            // Pick deepest matching visual dropzone cards
            var filtered = [];
            for (var a = 0; a < targets.length; a++) {
                var hasChildMatch = false;
                for (var b = 0; b < targets.length; b++) {
                    if (a !== b && targets[a].contains(targets[b])) {
                        hasChildMatch = true;
                        break;
                    }
                }
                if (!hasChildMatch) filtered.push(targets[a]);
            }

            if (filtered.length > $slotIndex) {
                return JSON.stringify(rectPayload(filtered[$slotIndex], { slotIndex: $slotIndex, totalZones: filtered.length }));
            }

            // Fallback: check section containing "Screenshot 1" / "Screenshot 2"
            if (fileInputs.length > $slotIndex) {
                var fi = fileInputs[$slotIndex];
                var wrap = fi.closest('label, div') || fi.parentElement || fi;
                return JSON.stringify(rectPayload(wrap, { slotIndex: $slotIndex, viaFileInputWrap: true }));
            }

            if (filtered.length > 0) {
                return JSON.stringify(rectPayload(filtered[0], { slotIndex: 0, fallbackFirst: true }));
            }
            if (fileInputs.length > 0) {
                var wrap0 = fileInputs[0].closest('label, div') || fileInputs[0].parentElement || fileInputs[0];
                return JSON.stringify(rectPayload(wrap0, { slotIndex: 0, viaFileInputWrap: true }));
            }

            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun checkUploadPreviewCountJs(): String = """
        (function() {
            var modal = document.querySelector('[role="dialog"], [aria-modal="true"]') || document.body;
            var modalText = (modal && modal.innerText) ? modal.innerText : '';
            var lower = modalText.toLowerCase();

            var imgs = modal.querySelectorAll('img');
            var imgPreviewCount = 0;
            for (var i = 0; i < imgs.length; i++) {
                var src = (imgs[i].getAttribute('src') || '');
                if (src.indexOf('blob:') === 0 || src.indexOf('data:image/') === 0) {
                    imgPreviewCount++;
                }
            }

            var replaceMatches = (lower.match(/to replace/g) || []).length;
            var fileInputsWithFiles = 0;
            var fileInputs = modal.querySelectorAll('input[type="file"]');
            for (var f = 0; f < fileInputs.length; f++) {
                if (fileInputs[f].files && fileInputs[f].files.length > 0) {
                    fileInputsWithFiles++;
                }
            }

            var previewCount = Math.max(imgPreviewCount, replaceMatches, fileInputsWithFiles);
            var submitReady = false;
            var submitText = '';
            var btns = modal.querySelectorAll('button, [role="button"]');
            for (var b = 0; b < btns.length; b++) {
                var txt = (btns[b].innerText || '').replace(/\s+/g, ' ').trim();
                var tl = txt.toLowerCase();
                if (tl.indexOf('submit proof') !== -1 || tl.indexOf('add both screenshot') !== -1 || tl.indexOf('add 1 more screenshot') !== -1) {
                    submitText = txt;
                    submitReady = (tl === 'submit proof' || tl.indexOf('submit proof') !== -1) && !btns[b].disabled;
                    break;
                }
            }

            var hasError = lower.indexOf('failed') !== -1 || lower.indexOf('error') !== -1 || lower.indexOf('invalid') !== -1;

            return JSON.stringify({
                previewCount: previewCount,
                submitReady: submitReady,
                submitText: submitText,
                hasError: hasError
            });
        })();
    """.trimIndent()

    fun findSubmitProofBtnJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var modal = document.querySelector('[role="dialog"], [aria-modal="true"]') || document.body;
            var btns = modal.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isVisibleEl(b)) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'submit proof' || txt.indexOf('submit proof') !== -1) {
                    return JSON.stringify(rectPayload(b, {
                        enabled: !b.disabled && b.getAttribute('aria-disabled') !== 'true',
                        text: txt
                    }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun findCancelTaskBtnJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var modal = document.querySelector('[role="dialog"], [aria-modal="true"]') || document.body;
            var btns = modal.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isVisibleEl(b)) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'cancel task' || txt === 'cancel') {
                    return JSON.stringify(rectPayload(b, { text: txt }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun xInspectPageJs(): String = """
        (function() {
            var url = window.location.href || '';
            var text = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = text.toLowerCase();

            var needsLogin = url.indexOf('/i/flow/login') !== -1 ||
                url.indexOf('/login') !== -1 ||
                (lower.indexOf('sign in to x') !== -1) ||
                (lower.indexOf('join x today') !== -1 && lower.indexOf('create account') !== -1);

            var unavailable = lower.indexOf("this account doesn't exist") !== -1 ||
                lower.indexOf('account suspended') !== -1 ||
                lower.indexOf("this page doesn't exist") !== -1;

            return JSON.stringify({
                url: url,
                needsLogin: needsLogin,
                unavailable: unavailable
            });
        })();
    """.trimIndent()

    fun xFindFollowBtnJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var testEl = document.querySelector('[data-testid$="-follow"]');
            if (testEl && isVisibleEl(testEl)) {
                var tTxt = (testEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (tTxt === 'follow' || tTxt === 'follow back') {
                    return JSON.stringify(rectPayload(testEl, { via: 'testid' }));
                }
            }

            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isVisibleEl(b)) continue;
                var rect = b.getBoundingClientRect();
                // Target profile header Follow button near top half, exclude tiny/stat elements
                if (rect.top > (window.innerHeight || 800) * 0.72) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'follow' || txt === 'follow back') {
                    return JSON.stringify(rectPayload(b, { via: 'text' }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun xIsFollowingJs(): String = """
        (function() {
            var unfollowEl = document.querySelector('[data-testid$="-unfollow"]');
            if (unfollowEl) return 'true';
            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                var rect = b.getBoundingClientRect();
                if (rect.top > (window.innerHeight || 800) * 0.72) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'following' || txt === 'requested' || txt === 'pending') {
                    return 'true';
                }
            }
            return 'false';
        })();
    """.trimIndent()

    fun igInspectPageJs(): String = """
        (function() {
            var url = window.location.href || '';
            var text = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = text.toLowerCase();

            var needsLogin = url.indexOf('/accounts/login') !== -1 ||
                url.indexOf('/challenge') !== -1 ||
                (!!document.querySelector('input[name="username"], input[name="password"]'));

            var unavailable = lower.indexOf("sorry, this page isn't available") !== -1 ||
                lower.indexOf('the link you followed may be broken') !== -1;

            return JSON.stringify({
                url: url,
                needsLogin: needsLogin,
                unavailable: unavailable
            });
        })();
    """.trimIndent()

    fun igFindPrimaryFollowBtnJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            // Strictly target the TOP profile Follow button, NEVER "Suggested for you" cards below!
            var suggestedHeadingY = 99999;
            var allNodes = document.querySelectorAll('span, h2, h3, h4, div');
            for (var k = 0; k < allNodes.length; k++) {
                var nt = (allNodes[k].innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (nt === 'suggested for you') {
                    var sr = allNodes[k].getBoundingClientRect();
                    if (sr.top > 100 && sr.top < suggestedHeadingY) {
                        suggestedHeadingY = sr.top;
                    }
                }
            }

            var root = document.querySelector('header') || document.querySelector('main') || document.body;
            var btns = root.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isVisibleEl(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.top >= suggestedHeadingY) continue;
                if (r.top > (window.innerHeight || 800) * 0.65) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'follow' || txt === 'follow back') {
                    return JSON.stringify(rectPayload(b, { top: r.top }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun igIsFollowingJs(): String = """
        (function() {
            var suggestedHeadingY = 99999;
            var allNodes = document.querySelectorAll('span, h2, h3, h4, div');
            for (var k = 0; k < allNodes.length; k++) {
                var nt = (allNodes[k].innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (nt === 'suggested for you') {
                    var sr = allNodes[k].getBoundingClientRect();
                    if (sr.top > 100 && sr.top < suggestedHeadingY) {
                        suggestedHeadingY = sr.top;
                    }
                }
            }
            var root = document.querySelector('header') || document.querySelector('main') || document.body;
            var btns = root.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                var r = b.getBoundingClientRect();
                if (r.top >= suggestedHeadingY) continue;
                if (r.top > (window.innerHeight || 800) * 0.65) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'following' || txt === 'requested') {
                    return 'true';
                }
            }
            return 'false';
        })();
    """.trimIndent()

    fun ytInspectPageJs(): String = """
        (function() {
            var url = window.location.href || '';
            var text = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = text.toLowerCase();
            var isSearch = url.indexOf('/results') !== -1;
            var isWatch = url.indexOf('/watch') !== -1 || url.indexOf('/shorts') !== -1;
            var isChannel = !isSearch && !isWatch && (url.indexOf('/@') !== -1 || url.indexOf('/channel/') !== -1 || url.indexOf('/c/') !== -1);
            var needsLogin = url.indexOf('accounts.google.com') !== -1 || lower.indexOf('sign in to confirm you’re not a bot') !== -1;
            var unavailable = lower.indexOf('this channel does not exist') !== -1 ||
                lower.indexOf('video unavailable') !== -1 ||
                lower.indexOf("this video isn't available anymore") !== -1;

            return JSON.stringify({
                url: url,
                isSearch: isSearch,
                isWatch: isWatch,
                isChannel: isChannel,
                needsLogin: needsLogin,
                unavailable: unavailable
            });
        })();
    """.trimIndent()

    fun ytFindChannelCardJs(channelHandle: String): String {
        val handleJson = JSONObject.quote(channelHandle.trim().removePrefix("@").lowercase())
        return """
            (function() {
                $SCROLL_HELPER_JS
                var handle = $handleJson;
                var links = document.querySelectorAll('a[href*="/@"], a[href*="/channel/"], a[href*="/c/"]');
                for (var i = 0; i < links.length; i++) {
                    var a = links[i];
                    if (!isVisibleEl(a)) continue;
                    var href = (a.getAttribute('href') || '').toLowerCase();
                    var txt = (a.innerText || '').toLowerCase();
                    if (!handle || href.indexOf('@' + handle) !== -1 || txt.indexOf('@' + handle) !== -1 || txt.indexOf(handle) !== -1 || txt.indexOf('view channel') !== -1) {
                        return JSON.stringify(rectPayload(a, { href: href }));
                    }
                }
                if (links.length > 0 && isVisibleEl(links[0])) {
                    return JSON.stringify(rectPayload(links[0], { fallbackFirstChannel: true }));
                }
                return JSON.stringify({ found: false });
            })();
        """.trimIndent()
    }

    fun ytFindSubscribeBtnJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"], ytm-subscribe-button-renderer button, yt-subscribe-button-view-model button');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isVisibleEl(b)) continue;
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                var aria = (b.getAttribute('aria-label') || '').toLowerCase();
                if (txt === 'subscribe' || (aria.indexOf('subscribe to') !== -1 && txt.indexOf('subscribed') === -1)) {
                    return JSON.stringify(rectPayload(b, { text: txt }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun ytIsSubscribedJs(): String = """
        (function() {
            var btns = document.querySelectorAll('button, [role="button"], ytm-subscribe-button-renderer button, yt-subscribe-button-view-model button');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                var txt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                var aria = (b.getAttribute('aria-label') || '').toLowerCase();
                if (txt === 'subscribed' || txt.indexOf('subscribed') === 0 || aria.indexOf('unsubscribe from') !== -1) {
                    return 'true';
                }
            }
            return 'false';
        })();
    """.trimIndent()

    fun ytClickVideosTabOrFirstVideoJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            var tabs = document.querySelectorAll('[role="tab"], a[href*="/videos"], yt-tab-shape');
            for (var i = 0; i < tabs.length; i++) {
                var t = tabs[i];
                if (!isVisibleEl(t)) continue;
                var tt = (t.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                var selected = t.getAttribute('aria-selected') === 'true' || (window.location.href || '').indexOf('/videos') !== -1;
                if (tt === 'videos' && !selected) {
                    return JSON.stringify(rectPayload(t, { action: 'click_videos_tab' }));
                }
            }

            var videos = document.querySelectorAll('a[href*="/watch?v="]');
            for (var j = 0; j < videos.length; j++) {
                var v = videos[j];
                if (!isVisibleEl(v)) continue;
                var r = v.getBoundingClientRect();
                if (r.width >= 80 && r.height >= 40) {
                    return JSON.stringify(rectPayload(v, { action: 'open_video', href: v.getAttribute('href') || '' }));
                }
            }
            return JSON.stringify({ found: false });
        })();
    """.trimIndent()

    fun ytEnsurePlayLikeAndGetProgressJs(): String = """
        (function() {
            $SCROLL_HELPER_JS
            // Auto-skip pre-roll ad if available
            var adSkipped = false;
            var skipBtns = document.querySelectorAll('.ytp-skip-ad-button, .ytp-ad-skip-button, .ytp-ad-skip-button-modern, button');
            for (var s = 0; s < skipBtns.length; s++) {
                var sb = skipBtns[s];
                if (!isVisibleEl(sb)) continue;
                var st = (sb.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (st === 'skip' || st.indexOf('skip ad') !== -1) {
                    try { sb.click(); adSkipped = true; } catch (e) {}
                    break;
                }
            }

            var video = document.querySelector('video');
            var isPlaying = false;
            var currentTime = 0;
            if (video) {
                if (video.paused) {
                    try { video.play(); } catch (e) {}
                }
                isPlaying = !video.paused && !video.ended;
                currentTime = video.currentTime || 0;
            }

            // Inspect thumbs-up Like button
            var isLiked = false;
            var likeBtn = null;
            var likeCandidates = document.querySelectorAll('button[aria-label*="like" i], [role="button"][aria-label*="like" i]');
            for (var i = 0; i < likeCandidates.length; i++) {
                var lb = likeCandidates[i];
                if (!isVisibleEl(lb)) continue;
                var aria = (lb.getAttribute('aria-label') || '').toLowerCase();
                if (aria.indexOf('dislike') !== -1) continue;
                if (aria.indexOf('like this video') !== -1 || aria.indexOf('like video') !== -1 || aria.indexOf('along with') !== -1 || aria === 'like') {
                    likeBtn = lb;
                    if (lb.getAttribute('aria-pressed') === 'true') {
                        isLiked = true;
                    }
                    break;
                }
            }

            if (likeBtn && !isLiked) {
                return JSON.stringify(rectPayload(likeBtn, {
                    isPlaying: isPlaying,
                    currentTime: currentTime,
                    isLiked: false,
                    needLikeTap: true,
                    adSkipped: adSkipped
                }));
            }

            return JSON.stringify({
                found: true,
                isPlaying: isPlaying,
                currentTime: currentTime,
                isLiked: isLiked,
                needLikeTap: false,
                adSkipped: adSkipped
            });
        })();
    """.trimIndent()
}
