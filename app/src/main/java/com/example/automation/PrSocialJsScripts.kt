package com.example.automation

object PrSocialJsScripts {

    private const val IG_TASK_FILTER_HELPER_JS = """
        var STRICT_FOLLOW_WHITELIST_RE = /\bfollow on instagram\b/i;
        var STRICT_FORBIDDEN_TASK_RE = /\b(comment|custom comment|like|коммент|лайк)\b/i;
        var FORBIDDEN_ICON_ATTR_RE = /(comment|message-circle|message-square|chat|speech|bubble|heart|thumb|like)/i;

        function isForbiddenTaskText(rawText) {
            if (!rawText) return false;
            var txtL = rawText.toLowerCase();
            if (STRICT_FORBIDDEN_TASK_RE.test(txtL)) return true;
            return txtL.indexOf('comment') !== -1 ||
                txtL.indexOf('custom comment') !== -1 ||
                txtL.indexOf('like') !== -1 ||
                txtL.indexOf('коммент') !== -1 ||
                txtL.indexOf('лайк') !== -1 ||
                txtL.indexOf('reel') !== -1 ||
                txtL.indexOf('story') !== -1 ||
                txtL.indexOf('share') !== -1 ||
                txtL.indexOf('repost') !== -1 ||
                txtL.indexOf('save post') !== -1 ||
                txtL.indexOf('higher pay') !== -1 ||
                txtL.indexOf('level a opens') !== -1;
        }

        function isForbiddenModalText(rawText) {
            if (!rawText) return false;
            var txtL = rawText.toLowerCase();
            if (STRICT_FORBIDDEN_TASK_RE.test(txtL)) return true;
            return txtL.indexOf('comment on instagram') !== -1 ||
                txtL.indexOf('like on instagram') !== -1 ||
                txtL.indexOf('custom comment') !== -1 ||
                txtL.indexOf('leave a comment') !== -1 ||
                txtL.indexOf('write a comment') !== -1 ||
                txtL.indexOf('add a comment') !== -1 ||
                txtL.indexOf('post a comment') !== -1 ||
                txtL.indexOf('like the post') !== -1 ||
                txtL.indexOf('like this post') !== -1 ||
                txtL.indexOf('like a post') !== -1;
        }

        function hasForbiddenTaskIconBadge(el) {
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
                if (FORBIDDEN_ICON_ATTR_RE.test(meta)) return true;
                if ((nd.tagName || '').toLowerCase() === 'svg') {
                    var ir = nd.getBoundingClientRect();
                    if (ir.width > 30 || ir.height > 30) continue; // Ignore main IG camera logo
                    if (nd.querySelector('linearGradient, radialGradient')) continue;
                    var hasCircle = !!nd.querySelector('circle');
                    var hasLine = !!nd.querySelector('line');
                    var hasRect = !!nd.querySelector('rect');
                    if (hasCircle && hasLine) continue; // Legitimate user+ follower badge
                    if (!hasCircle && !hasLine && !hasRect) {
                        var paths = nd.querySelectorAll('path');
                        for (var pi = 0; pi < paths.length; pi++) {
                            var pd = (paths[pi].getAttribute('d') || '').toLowerCase();
                            // Classic Lucide/Material heart & comment bubble path signatures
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

        function isStrictInstagramFollowRow(el, normalizedText) {
            if (!el || !normalizedText) return false;
            if (normalizedText.length >= 300) return false;
            var txtL = normalizedText.toLowerCase();
            if (/tasks?\s*[•·]\s*@/.test(txtL) ||
                txtL.indexOf('top reward') !== -1 ||
                txtL.indexOf('task in progress') !== -1 ||
                txtL.indexOf('all networks') !== -1) {
                return false;
            }
            if (!STRICT_FOLLOW_WHITELIST_RE.test(normalizedText)) return false;
            if (isForbiddenTaskText(txtL)) return false;
            if (txtL.split('follow on instagram').length - 1 !== 1) return false;
            if (normalizedText.indexOf('$') === -1 && txtL.indexOf('left') === -1 && normalizedText.indexOf('@') === -1) return false;
            if (hasForbiddenTaskIconBadge(el)) return false;
            return true;
        }

        function isForbiddenInstagramTaskRow(el, normalizedText) {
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
            var isIgRow = txtL.indexOf('instagram') !== -1;
            return (isIgRow && (isForbiddenTaskText(txtL) || hasForbiddenTaskIconBadge(el))) ||
                (txtL.indexOf('follow on instagram') !== -1 && (isForbiddenTaskText(txtL) || hasForbiddenTaskIconBadge(el)));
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

                // Resolve ONLY to an interactive/pill wrapper whose OWN innerText is still strictly "continue"
                // Never climb up to the outer dark "Task in progress / Follow on Instagram" banner!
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
                try {
                    var tst = window.getComputedStyle(target);
                    if (tst.display === 'none' || tst.visibility === 'hidden' || parseFloat(tst.opacity || '1') <= 0.1) continue;
                } catch (e) {}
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
                        if (rect.left >= pr.left + pr.width * 0.45) {
                            onRightSide = true;
                        }
                        break;
                    }
                    p = p.parentElement;
                }

                var tag = (target.tagName || '').toLowerCase();
                var role = (target.getAttribute && (target.getAttribute('role') || '').toLowerCase()) || '';
                var isSemanticBtn = (tag === 'button' || tag === 'a' || role === 'button') ? 1 : 0;
                var area = rect.width * rect.height;
                var score = (inBanner ? 1000000 : 0) + (onRightSide ? 200000 : 0) + (isSemanticBtn * 50000) + Math.min(area, 20000);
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

    val INSPECT_MAIN_PAGE = """
        (function() {
            $VISIBILITY_HELPER_JS
            $IG_TASK_FILTER_HELPER_JS
            $FIND_CONTINUE_BUTTON_HELPER_JS
            $CATEGORY_STRIP_HELPER_JS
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

            var MONEY_EXACT_RE = /^\$\s*[0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]+)?$|^\$\s*[0-9]+(?:\.[0-9]+)?$/;
            var MONEY_FIND_RE = /\$\s*[0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]+)?|\$\s*[0-9]+(?:\.[0-9]+)?/;
            function isInsideModalDialog(el) {
                var cur = el;
                while (cur && cur !== document.body) {
                    if (cur.getAttribute && (cur.getAttribute('role') === 'dialog' || cur.getAttribute('aria-modal') === 'true')) {
                        return true;
                    }
                    cur = cur.parentElement;
                }
                return false;
            }
            function cleanMoney(str) {
                return (str || '').replace(/\s+/g, '').replace(/,/g, '');
            }

            var balance = '';
            var pendingBalance = '';

            // 1. Check for dedicated "Balance" card (e.g. /dashboard hero card)
            var labelNodes = document.querySelectorAll('div, span, p, h1, h2, h3, h4, label, small, strong');
            for (var bi = 0; bi < labelNodes.length; bi++) {
                var lblEl = labelNodes[bi];
                if (!isElVisible(lblEl) || isInsideModalDialog(lblEl)) continue;
                var lt = (lblEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (!lt || lt.length > 26) continue;
                if (lt === 'balance' || lt === 'available balance' || lt === 'my balance' || lt === 'main balance') {
                    var box = lblEl.parentElement;
                    for (var up = 0; up < 3 && box && box !== document.body; up++) {
                        var boxText = (box.innerText || '').replace(/\s+/g, ' ').trim();
                        if (boxText.length <= 220) {
                            // Trim anything starting at "on review" / "pending" so we never capture pending money
                            var cutIdx = boxText.toLowerCase().search(/\bon review\b|\bpending\b|\bin review\b/);
                            var headSlice = cutIdx > 0 ? boxText.substring(0, cutIdx) : boxText;
                            var bm = headSlice.match(MONEY_FIND_RE);
                            if (bm) {
                                balance = cleanMoney(bm[0]);
                                break;
                            }
                        }
                        box = box.parentElement;
                    }
                    if (balance) break;
                }
            }

            // 2. Check for top header balance pill (e.g. "$0.18" pill on /tasks)
            if (!balance) {
                var headerEls = document.querySelectorAll('header a, header button, header span, header div, nav a, nav button, a, button, span, div');
                for (var hi = 0; hi < headerEls.length; hi++) {
                    var hEl = headerEls[hi];
                    if (!isElVisible(hEl) || isInsideModalDialog(hEl)) continue;
                    var hr = hEl.getBoundingClientRect();
                    if (hr.top < -4 || hr.top > 130 || hr.height <= 0 || hr.height > 64) continue;
                    if (hEl.children && hEl.children.length > 2) continue;
                    var ht = (hEl.innerText || '').replace(/\s+/g, ' ').trim();
                    if (ht && ht.length <= 18 && MONEY_EXACT_RE.test(ht)) {
                        balance = cleanMoney(ht);
                        break;
                    }
                }
            }

            // 3. Parse separate "On review" / "Pending" balance tile (never added to available balance)
            for (var pi = 0; pi < labelNodes.length; pi++) {
                var pLblEl = labelNodes[pi];
                if (!isElVisible(pLblEl) || isInsideModalDialog(pLblEl)) continue;
                var pt = (pLblEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (!pt || pt.length > 24) continue;
                if (pt === 'on review' || pt === 'pending' || pt === 'pending balance' || pt === 'in review') {
                    var pBox = pLblEl.parentElement;
                    for (var pup = 0; pup < 3 && pBox && pBox !== document.body; pup++) {
                        var pText = (pBox.innerText || '').replace(/\s+/g, ' ').trim();
                        if (pText.length <= 120) {
                            var pm = pText.match(MONEY_FIND_RE);
                            if (pm) {
                                pendingBalance = cleanMoney(pm[0]);
                                break;
                            }
                        }
                        pBox = pBox.parentElement;
                    }
                    if (pendingBalance) break;
                }
            }

            var isOnTasks = path.indexOf('/tasks') !== -1;

            function isDarkBg(el) {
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

            var headerTaskCount = 0;
            var headerIgMatch = bodyText.match(/Instagram[\s\r\n]+(\d+)\s+tasks?\s*[•·]\s*@/i);
            if (headerIgMatch) {
                headerTaskCount = parseInt(headerIgMatch[1], 10) || 0;
            }
            var isAllNetworksHeader = /all networks[\s\r\n]+\d+\s+tasks?/i.test(bodyText);

            var isAllPillDark = false;
            var isIgPillDark = false;
            var hasOtherPillDark = false;
            try {
                var stripInfo = collectCategoryNetworkStripInfo();
                isAllPillDark = !!stripInfo.isAllDark;
                for (var fk = 0; fk < stripInfo.pills.length; fk++) {
                    var pillItem = stripInfo.pills[fk];
                    if (pillItem.isDark) {
                        var pillScore = scoreInstagramPill(pillItem.el);
                        if (pillScore >= 30) {
                            isIgPillDark = true;
                        } else {
                            hasOtherPillDark = true;
                        }
                    }
                }
            } catch (e) {}

            var hasOtherPlatformRows =
                lower.indexOf('follow on telegram') !== -1 ||
                lower.indexOf('join telegram') !== -1 ||
                lower.indexOf('subscribe on telegram') !== -1 ||
                lower.indexOf('follow on tiktok') !== -1 ||
                lower.indexOf('like on tiktok') !== -1 ||
                lower.indexOf('subscribe on youtube') !== -1 ||
                lower.indexOf('follow on youtube') !== -1 ||
                lower.indexOf('follow on vk') !== -1 ||
                lower.indexOf('follow on twitter') !== -1 ||
                lower.indexOf('follow on threads') !== -1;

            var hasVisibleIgRowsBelow = false;
            var rowScanEls = document.querySelectorAll('div, a, button, li, article');
            for (var rse = 0; rse < rowScanEls.length; rse++) {
                var rEl = rowScanEls[rse];
                if (!isElVisible(rEl)) continue;
                if (isInsideTaskBannerOrNotice(rEl)) continue;
                var rRect = rEl.getBoundingClientRect();
                if (rRect.top < 110 || rRect.height < 32 || rRect.height > 320 || rRect.width < 140) continue;
                var rTxt = (rEl.innerText || '').replace(/\s+/g, ' ').trim();
                if (isStrictInstagramFollowRow(rEl, rTxt)) {
                    hasVisibleIgRowsBelow = true;
                    break;
                }
            }

            var isInstagramSelected = false;
            if (isOnTasks) {
                if (headerIgMatch) {
                    isInstagramSelected = true;
                } else {
                    var hasIgHeader = false;
                    var hasOtherPlatformHeader = false;
                    var headings = document.querySelectorAll('h1, h2, h3, div, span, p');
                    for (var h = 0; h < headings.length; h++) {
                        var hEl = headings[h];
                        if (!isElVisible(hEl)) continue;
                        var hr = hEl.getBoundingClientRect();
                        if (hr.top < 40 || hr.top > 760) continue;
                        var ht = (hEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                        if (ht === 'instagram' || /^instagram\s+\d+\s+tasks?/.test(ht)) {
                            hasIgHeader = true;
                        } else if (
                            /^(tiktok|youtube|telegram|twitter|x|facebook|vk|threads)(\s+\d+\s+tasks?)?$/.test(ht) ||
                            /^(tiktok|youtube|telegram|twitter|facebook|vk|threads)\s+\d+\s+tasks?\s*•/.test(ht)
                        ) {
                            hasOtherPlatformHeader = true;
                        }
                    }
                    isInstagramSelected = !isAllNetworksHeader && (
                        (hasIgHeader && !hasOtherPlatformHeader) ||
                        (isIgPillDark && !isAllPillDark && !hasOtherPlatformHeader) ||
                        (!isAllPillDark && !hasOtherPillDark && !hasOtherPlatformHeader && !hasOtherPlatformRows && hasVisibleIgRowsBelow)
                    );
                }
            }

            var modalState = 'none';
            var modalReward = '';
            var modalUsername = '';
            var modalIgUrl = '';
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
                if (btl.indexOf('check my follow') !== -1) {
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
                        curLower.indexOf('follow on instagram') !== -1 ||
                        curLower.indexOf('custom comment') !== -1 ||
                        curLower.indexOf('comment on instagram') !== -1 ||
                        curLower.indexOf('like on instagram') !== -1 ||
                        curLower.indexOf('copy the comment') !== -1 ||
                        curLower.indexOf('paste the comment') !== -1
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
                modalLower.indexOf('finish "follow on instagram" or cancel it') !== -1 ||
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
                var followHeaderIdx = scopedText.toLowerCase().indexOf('follow on instagram');
                if (followHeaderIdx !== -1) {
                    scopedText = scopedText.substring(followHeaderIdx + 'follow on instagram'.length);
                }
                var accountLabelIdx = scopedText.search(/\bACCOUNT\b/i);
                var headerSlice = accountLabelIdx !== -1 ? scopedText.substring(0, accountLabelIdx) : scopedText;
                var userMatch = headerSlice.match(/@[a-zA-Z0-9._]{2,40}/);
                if (!userMatch) {
                    userMatch = modalText.match(/@[a-zA-Z0-9._]{2,40}/);
                }
                if (userMatch) modalUsername = userMatch[0];

                var linkScope = modalContainer || document;
                var links = linkScope.querySelectorAll('a[href*="instagram"]');
                for (var m = 0; m < links.length; m++) {
                    var hrefVal = links[m].getAttribute('href') || '';
                    if (hrefVal.indexOf('instagram') !== -1) {
                        modalIgUrl = hrefVal;
                        break;
                    }
                }
                if (!modalIgUrl) {
                    var igTextMatch = modalText.match(/https?:\/\/(?:www\.)?instagram\.com\/[a-zA-Z0-9._\/?=-]+/i);
                    if (igTextMatch) modalIgUrl = igTextMatch[0];
                }
                if (!modalReward) {
                    var rewMatch = modalText.match(/REWARD\s*(\$[0-9]+(?:\.[0-9]+)?)/i);
                    if (rewMatch) modalReward = rewMatch[1];
                }
            }

            // Count ONLY strict Follow on Instagram tasks (never Comment/Like tasks or forbidden icon badges)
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
                if (isStrictInstagramFollowRow(row, txt)) {
                    var dup = false;
                    for (var s = 0; s < seenTops.length; s++) {
                        if (Math.abs(seenTops[s] - rr.top) < 12) { dup = true; break; }
                    }
                    if (!dup) {
                        seenTops.push(rr.top);
                        taskCount++;
                    }
                } else if (isForbiddenInstagramTaskRow(row, txt)) {
                    var badDup = false;
                    for (var bs = 0; bs < seenBadTops.length; bs++) {
                        if (Math.abs(seenBadTops[bs] - rr.top) < 12) { badDup = true; break; }
                    }
                    if (!badDup) {
                        seenBadTops.push(rr.top);
                        skippedNonFollowCount++;
                    }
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
                 lower.indexOf('finish "follow on instagram" or cancel it') !== -1 ||
                 lower.indexOf('open that task') !== -1)) {
                var visNodes = document.querySelectorAll('[role="dialog"], [aria-modal="true"], div, section, button, [role="button"], p');
                for (var vn = 0; vn < visNodes.length; vn++) {
                    var vEl = visNodes[vn];
                    if (!isElVisible(vEl)) continue;
                    var vt = (vEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (vt && vt.length <= 900 &&
                        (vt.indexOf('you have another task in progress') !== -1 ||
                         vt.indexOf('open that task') !== -1 ||
                         vt.indexOf('finish "follow on instagram" or cancel it') !== -1)) {
                        modalState = 'another_in_progress';
                        break;
                    }
                }
            }

            var hasTaskInProgressBanner = (isOnTasks && modalState === 'none') ? !!findContinueButton(false) : false;

            var isForbiddenTask = (modalState === 'start_ready' || modalState === 'in_progress') &&
                (!STRICT_FOLLOW_WHITELIST_RE.test(modalText) || isForbiddenModalText(modalText) ||
                    ((modalLower.indexOf('like on') !== -1 || modalLower.indexOf('comment on') !== -1 || modalLower.indexOf('custom comment') !== -1) &&
                        modalLower.indexOf('follow on') === -1));

            return JSON.stringify({
                url: url,
                isLogin: isLogin,
                isCaptcha: isCaptcha,
                isTasksPaused: isTasksPaused,
                isFollowsChecking: isFollowsChecking,
                hasTaskInProgressBanner: hasTaskInProgressBanner,
                balance: balance,
                pendingBalance: pendingBalance,
                isOnTasks: isOnTasks,
                hasTasksNav: hasTasksNav,
                isInstagramSelected: isInstagramSelected,
                headerTaskCount: headerTaskCount,
                taskCount: taskCount,
                skippedNonFollowCount: skippedNonFollowCount,
                isEndOfList: isEndOfList,
                modalState: modalState,
                isForbiddenTask: isForbiddenTask,
                modalReward: modalReward,
                modalUsername: modalUsername,
                modalIgUrl: modalIgUrl
            });
        })();
    """.trimIndent()

    // Scroll task list calmly into view (NEVER click notice/promo banners)
    val REVEAL_TASKS_LIST = """
        (function() {
            $VISIBILITY_HELPER_JS
            var action = 'scrolled';
            try {
                window.scrollTo({ top: 260, behavior: 'smooth' });
            } catch (e) {
                window.scrollTo(0, 260);
            }
            var scrollers = document.querySelectorAll('main, div, section');
            for (var s = 0; s < scrollers.length; s++) {
                var sc = scrollers[s];
                if (sc.scrollHeight > sc.clientHeight + 80 && sc.clientHeight > 200) {
                    if (sc.scrollTop < 200) {
                        sc.scrollTop = 260;
                    }
                }
            }
            return action;
        })();
    """.trimIndent()

    // Target 1: Bottom Nav "Tasks" button ONLY (bottom 25%, NEVER "My tasks"), with Dashboard "Find tasks" secondary fallback
    val FIND_TASKS_NAV_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-tasks-nav="1"]');
            for (var p = 0; p < prev.length; p++) {
                prev[p].removeAttribute('data-pr-tasks-nav');
            }
            var els = document.querySelectorAll('a[href*="/tasks"], button, [role="button"], a, div, span');
            var best = null;
            var bestScore = -99999999;
            var minTop = window.innerHeight * 0.72;
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (!isElVisible(el)) continue;
                var r = el.getBoundingClientRect();
                if (r.width <= 0 || r.height <= 0 || r.top < minTop) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt === 'my tasks' || txt.indexOf('my tasks') !== -1) continue;
                var target = (el.closest ? el.closest('a, button, [role="button"]') : null) || el;
                if (!isElVisible(target)) continue;
                var tTxt = (target.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (tTxt === 'my tasks' || tTxt.indexOf('my tasks') !== -1) continue;
                var href = (target.getAttribute && (target.getAttribute('href') || '').toLowerCase()) || '';
                var isTasksExact = (txt === 'tasks' || tTxt === 'tasks');
                var isTasksHref = (href === '/tasks' || href.endsWith('/tasks')) && (tTxt === '' || tTxt === 'tasks');
                if (isTasksExact || isTasksHref) {
                    var tr = target.getBoundingClientRect();
                    if (tr.width <= 20 || tr.width > window.innerWidth * 0.45 || tr.height <= 20 || tr.height > 140) continue;
                    var tag = (target.tagName || '').toLowerCase();
                    var isSemantic = (tag === 'a' || tag === 'button' || target.getAttribute('role') === 'button') ? 1 : 0;
                    var sc = (isSemantic * 10000) + (isTasksHref ? 5000 : 0) + (tr.width * tr.height);
                    if (sc > bestScore) {
                        bestScore = sc;
                        best = target;
                    }
                }
            }
            if (!best) {
                var dashBtns = document.querySelectorAll('a[href*="/tasks"], button, [role="button"], a');
                for (var j = 0; j < dashBtns.length; j++) {
                    var db = dashBtns[j];
                    if (!isElVisible(db)) continue;
                    var dTxt = (db.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (dTxt.indexOf('find tasks') !== -1) {
                        best = db;
                        break;
                    }
                }
            }
            if (best) {
                best.setAttribute('data-pr-tasks-nav', '1');
                var br = best.getBoundingClientRect();
                return JSON.stringify({
                    found: true,
                    scrolled: false,
                    x: br.left + br.width / 2,
                    y: br.top + br.height / 2,
                    width: br.width,
                    height: br.height,
                    innerWidth: window.innerWidth,
                    innerHeight: window.innerHeight
                });
            }
            return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val CLICK_TASKS_NAV_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var el = document.querySelector('[data-pr-tasks-nav="1"]');
            if (el && isElVisible(el)) {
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

    private const val CATEGORY_STRIP_HELPER_JS = """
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

        function collectCategoryNetworkStripInfo() {
            var minStripTop = 0;
            var maxStripBottom = window.innerHeight * 0.85;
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
                if (cr.bottom < 20 || cr.top > maxStripBottom) continue;
                if (cr.width < 12 || cr.width > 190 || cr.height < 10 || cr.height > 170) continue;

                // Walk UP 1..6 levels from "All" to locate the true horizontal 2..12-card strip container
                var card = c;
                for (var up = 0; up < 6 && card && card.parentElement && card.parentElement !== document.body; up++) {
                    var p = card.parentElement;
                    var pTextL = (p.innerText || '').toLowerCase();
                    if (pTextL.indexOf('my tasks') !== -1 && pTextL.indexOf('wallet') !== -1) break;
                    var cardRect = card.getBoundingClientRect();
                    if (cardRect.bottom >= minStripTop + 20 && cardRect.top <= maxStripBottom &&
                        cardRect.width >= 40 && cardRect.width <= 190 &&
                        cardRect.height >= 40 && cardRect.height <= 170 &&
                        p.children.length >= 2 && p.children.length <= 12) {
                        var horizCards = [];
                        var hasDigitSibling = false;
                        for (var s = 0; s < p.children.length; s++) {
                            var sib = p.children[s];
                            if (!isElVisible(sib)) continue;
                            var sr = sib.getBoundingClientRect();
                            if (sr.width >= 40 && sr.width <= 190 &&
                                sr.height >= 40 && sr.height <= 170 &&
                                Math.abs(sr.top - cardRect.top) < 36 &&
                                (sib === card || sr.left >= cardRect.right - 12 || sr.right <= cardRect.left + 12)) {
                                horizCards.push(sib);
                                if (sib !== card && /\d/.test(sib.innerText || '')) {
                                    hasDigitSibling = true;
                                }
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
                    if (r.width < 40 || r.width > 190 || r.height < 40 || r.height > 170) continue;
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

        function classifyRgbSample(r, g, b, stats) {
            if (r > 235 && g > 235 && b > 235) return; // white
            if (r < 35 && g < 35 && b < 35) return;    // black
            var maxC = Math.max(r, g, b);
            var minC = Math.min(r, g, b);
            if (maxC - minC < 22) return;              // neutral grey
            if (b > r + 40 && b > g + 15) {
                stats.blue++;
            } else if (r > 195 && g < 35 && b < 35) {
                stats.pureRed++;
            } else if (r >= 200 && g >= 90 && b <= 115 && (r - b) >= 85) {
                stats.warm++;
            } else if (r >= 195 && g <= 115 && b >= 45 && (r - g) >= 80) {
                stats.pink++;
            } else if (r >= 95 && b >= 130 && g <= 105 && (b - g) >= 35) {
                stats.purple++;
            }
        }

        function parseColorsIntoStats(blob, stats) {
            if (!blob) return;
            var rgbRe = /rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?\s*\)/gi;
            var m;
            while ((m = rgbRe.exec(blob)) !== null) {
                var a = m[4] !== undefined ? parseFloat(m[4]) : 1;
                if (a < 0.25) continue;
                classifyRgbSample(parseInt(m[1], 10), parseInt(m[2], 10), parseInt(m[3], 10), stats);
            }
            var hex6Re = /#([0-9a-f]{2})([0-9a-f]{2})([0-9a-f]{2})\b/gi;
            while ((m = hex6Re.exec(blob)) !== null) {
                classifyRgbSample(parseInt(m[1], 16), parseInt(m[2], 16), parseInt(m[3], 16), stats);
            }
            var hex3Re = /#([0-9a-f])([0-9a-f])([0-9a-f])\b/gi;
            while ((m = hex3Re.exec(blob)) !== null) {
                classifyRgbSample(parseInt(m[1] + m[1], 16), parseInt(m[2] + m[2], 16), parseInt(m[3] + m[3], 16), stats);
            }
        }

        function sampleImageColors(img, stats) {
            try {
                if (!img || !img.complete || img.naturalWidth <= 0 || img.naturalHeight <= 0) return false;
                var cv = document.createElement('canvas');
                cv.width = 16;
                cv.height = 16;
                var ctx = cv.getContext('2d');
                if (!ctx) return false;
                ctx.drawImage(img, 0, 0, 16, 16);
                var data = ctx.getImageData(0, 0, 16, 16).data;
                for (var i = 0; i < data.length; i += 4) {
                    if (data[i + 3] < 100) continue;
                    classifyRgbSample(data[i], data[i + 1], data[i + 2], stats);
                }
                return true;
            } catch (e) {
                return false;
            }
        }

        function scoreInstagramPill(el) {
            if (!el) return -100;
            var txtLower = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
            if (txtLower === 'all' || /^all\b/.test(txtLower) || txtLower.indexOf('+') !== -1 ||
                txtLower.indexOf('...') !== -1 || txtLower.indexOf('•••') !== -1) {
                return -100;
            }

            var attrChunks = [];
            var colorChunks = [];
            var nodes = [el];
            var desc = el.querySelectorAll('*');
            for (var d = 0; d < desc.length; d++) {
                nodes.push(desc[d]);
            }
            var stats = { blue: 0, pureRed: 0, warm: 0, pink: 0, purple: 0 };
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
                try {
                    var cs = window.getComputedStyle(nd);
                    if (cs.backgroundColor) colorChunks.push(cs.backgroundColor);
                    if (cs.backgroundImage && cs.backgroundImage !== 'none') colorChunks.push(cs.backgroundImage);
                    if (cs.fill && cs.fill !== 'none') colorChunks.push(cs.fill);
                    if (cs.stopColor) colorChunks.push(cs.stopColor);
                } catch (e) {}
            }
            var attrBlob = attrChunks.join(' ');
            var colorBlob = colorChunks.join(' ');
            parseColorsIntoStats(colorBlob, stats);

            var imgs = el.querySelectorAll('img');
            for (var im = 0; im < imgs.length; im++) {
                sampleImageColors(imgs[im], stats);
            }

            // Strict disqualification of competing networks by text/attributes
            if (attrBlob.indexOf('telegram') !== -1 || attrBlob.indexOf('tiktok') !== -1 ||
                attrBlob.indexOf('youtube') !== -1 || /\bvk\b/.test(attrBlob) ||
                attrBlob.indexOf('twitter') !== -1 || attrBlob.indexOf('facebook') !== -1 ||
                attrBlob.indexOf('threads') !== -1 || attrBlob.indexOf('whatsapp') !== -1 ||
                attrBlob.indexOf('reddit') !== -1 || attrBlob.indexOf('discord') !== -1) {
                return -100;
            }
            if (txtLower.indexOf('telegram') !== -1 || txtLower.indexOf('tiktok') !== -1 ||
                txtLower.indexOf('youtube') !== -1 || /\bvk\b/.test(txtLower)) {
                return -100;
            }

            // Strict color-hue disqualification: Telegram/VK/Twitter/FB blue OR YouTube pure red (when no Instagram warm/pink hues!)
            if (stats.blue > 0 && stats.warm === 0 && stats.pink === 0) {
                return -100;
            }
            if (stats.pureRed > 0 && stats.warm === 0 && stats.pink === 0 && stats.purple === 0) {
                return -100;
            }

            var score = 0;
            if (attrBlob.indexOf('instagram') !== -1 || attrBlob.indexOf('insta') !== -1) {
                score += 100;
            }

            // Instagram signature: yellow/orange + pink/magenta + purple (real parsed colors from CSS, SVG, or img canvas)
            var igHueFamilies = (stats.warm > 0 ? 1 : 0) + (stats.pink > 0 ? 1 : 0) + (stats.purple > 0 ? 1 : 0);
            if (igHueFamilies >= 2) {
                score += 80;
            } else if (stats.warm > 0 || stats.pink > 0) {
                score += 45;
            }

            var svgs = el.querySelectorAll('svg');
            var hasMultiStopGradient = false;
            var hasIgCameraGeometry = false;
            var hasDualCircleCamera = false;
            for (var sv = 0; sv < svgs.length; sv++) {
                var svg = svgs[sv];
                var grads = svg.querySelectorAll('linearGradient, radialGradient');
                var stops = svg.querySelectorAll('stop');
                if ((grads.length > 0 && stops.length >= 2) || stops.length >= 3) {
                    hasMultiStopGradient = true;
                }
                var rects = svg.querySelectorAll('rect');
                var circles = svg.querySelectorAll('circle');
                var paths = svg.querySelectorAll('path');
                var lines = svg.querySelectorAll('line');
                if (rects.length > 0 && (circles.length >= 1 || (paths.length >= 1 && lines.length >= 1))) {
                    hasIgCameraGeometry = true;
                }
                if (circles.length >= 2) {
                    hasDualCircleCamera = true;
                }
            }

            if (hasMultiStopGradient && stats.blue === 0 && stats.pureRed === 0) {
                score += 30;
            }
            if (hasIgCameraGeometry || hasDualCircleCamera) {
                score += 35;
            }
            return score;
        }

        function isInstagramHeaderCurrentlyActive() {
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            if (/Instagram[\s\r\n]+\d+\s+tasks?\s*[•·]\s*@/i.test(bodyText)) {
                return true;
            }
            if (/all networks[\s\r\n]+\d+\s+tasks?/i.test(bodyText)) {
                return false;
            }
            var lower = bodyText.toLowerCase();
            var hasIg = false;
            var hasOther = false;
            var headings = document.querySelectorAll('h1, h2, h3, div, span, p');
            for (var h = 0; h < headings.length; h++) {
                var hEl = headings[h];
                if (!isElVisible(hEl)) continue;
                var hr = hEl.getBoundingClientRect();
                if (hr.top < 40 || hr.top > 760) continue;
                var ht = (hEl.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (ht === 'instagram' || /^instagram\s+\d+\s+tasks?/.test(ht)) {
                    hasIg = true;
                } else if (/^(tiktok|youtube|telegram|twitter|x|facebook|vk|threads)(\s+\d+\s+tasks?)?$/.test(ht) ||
                           /^(tiktok|youtube|telegram|twitter|facebook|vk|threads)\s+\d+\s+tasks?\s*[•·]/.test(ht)) {
                    hasOther = true;
                }
            }
            if (hasIg && !hasOther) return true;
            if (hasOther) return false;

            var stripInfo = collectCategoryNetworkStripInfo();
            var anyDarkOtherPill = false;
            var igPillDark = false;
            for (var p = 0; p < stripInfo.pills.length; p++) {
                var pill = stripInfo.pills[p];
                var sc = scoreInstagramPill(pill.el);
                if (pill.isDark) {
                    if (sc >= 30) igPillDark = true;
                    else anyDarkOtherPill = true;
                }
            }
            if (!stripInfo.isAllDark && igPillDark) return true;
            if (stripInfo.isAllDark || anyDarkOtherPill) return false;

            var hasOtherPlatformRows =
                lower.indexOf('follow on telegram') !== -1 ||
                lower.indexOf('join telegram') !== -1 ||
                lower.indexOf('follow on tiktok') !== -1 ||
                lower.indexOf('subscribe on youtube') !== -1 ||
                lower.indexOf('follow on vk') !== -1;
            if (hasOtherPlatformRows) return false;

            var rows = document.querySelectorAll('div, a, button, li, article');
            for (var r = 0; r < rows.length; r++) {
                var row = rows[r];
                if (!isElVisible(row)) continue;
                var rr = row.getBoundingClientRect();
                if (rr.top < 110 || rr.height < 32 || rr.height > 320 || rr.width < 140) continue;
                var rt = (row.innerText || '').replace(/\s+/g, ' ').trim();
                var rtl = rt.toLowerCase();
                var isBadIg = /\b(comment|custom comment|like|коммент|лайк)\b/i.test(rtl) ||
                    rtl.indexOf('comment') !== -1 ||
                    rtl.indexOf('like') !== -1 ||
                    rtl.indexOf('коммент') !== -1 ||
                    rtl.indexOf('лайк') !== -1 ||
                    rtl.indexOf('reel') !== -1 ||
                    rtl.indexOf('story') !== -1 ||
                    rtl.indexOf('share') !== -1 ||
                    rtl.indexOf('repost') !== -1 ||
                    rtl.indexOf('higher pay') !== -1 ||
                    rtl.indexOf('level a opens') !== -1;
                if (!isBadIg &&
                    /\bfollow on instagram\b/i.test(rt) &&
                    (rt.indexOf('$') !== -1 || rtl.indexOf('left') !== -1 || rt.indexOf('@') !== -1) &&
                    rt.length < 300) {
                    return true;
                }
            }
            return false;
        }
    """

    // Target 2: Identify Instagram category outer card strictly inside the 2..6-card horizontal strip
    fun findInstagramCategoryCoordsScript(wrongIndicesJson: String = "[]"): String = """
        (function() {
            $VISIBILITY_HELPER_JS
            $CATEGORY_STRIP_HELPER_JS
            var prevCards = document.querySelectorAll('[data-pr-ig-card="1"]');
            for (var pc = 0; pc < prevCards.length; pc++) {
                prevCards[pc].removeAttribute('data-pr-ig-card');
            }
            if (isInstagramHeaderCurrentlyActive()) {
                return JSON.stringify({
                    found: false,
                    alreadySelected: true,
                    scrolled: false,
                    matchedIndex: -1,
                    totalPills: 0,
                    score: 100,
                    x: 0,
                    y: 0,
                    width: 0,
                    height: 0,
                    innerWidth: window.innerWidth,
                    innerHeight: window.innerHeight
                });
            }
            var excluded = {};
            var wrongList = $wrongIndicesJson;
            if (wrongList && wrongList.length) {
                for (var w = 0; w < wrongList.length; w++) {
                    excluded[wrongList[w]] = true;
                }
            }
            var stripInfo = collectCategoryNetworkStripInfo();
            var pills = stripInfo.pills;
            var bestIdx = -1;
            var bestStripIdx = -1;
            var bestScore = -9999;
            for (var i = 0; i < pills.length; i++) {
                if (excluded[pills[i].stripIndex]) continue;
                var sc = scoreInstagramPill(pills[i].el);
                if (sc > bestScore) {
                    bestScore = sc;
                    bestIdx = i;
                    bestStripIdx = pills[i].stripIndex;
                }
            }
            if (bestIdx >= 0 && bestScore >= 30) {
                var targetEl = pills[bestIdx].el;
                targetEl.setAttribute('data-pr-ig-card', '1');
                var didScroll = false;
                var rawRect = targetEl.getBoundingClientRect();
                if (rawRect.top < 50 || rawRect.bottom > window.innerHeight * 0.85) {
                    try {
                        targetEl.scrollIntoView({ behavior: 'instant', block: 'center' });
                        didScroll = true;
                    } catch (e) {}
                }
                var target = targetEl.getBoundingClientRect();
                return JSON.stringify({
                    found: true,
                    alreadySelected: false,
                    scrolled: didScroll,
                    matchedIndex: bestStripIdx,
                    totalPills: pills.length,
                    score: bestScore,
                    x: target.left + target.width / 2,
                    y: target.top + target.height / 2,
                    width: target.width,
                    height: target.height,
                    innerWidth: window.innerWidth,
                    innerHeight: window.innerHeight
                });
            }
            return JSON.stringify({
                found: false,
                alreadySelected: false,
                scrolled: false,
                matchedIndex: bestStripIdx,
                totalPills: pills.length,
                score: bestScore,
                x: 0,
                y: 0,
                width: 0,
                height: 0,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val FIND_INSTAGRAM_CATEGORY_COORDS = findInstagramCategoryCoordsScript("[]")

    val CLICK_INSTAGRAM_CATEGORY_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var card = document.querySelector('[data-pr-ig-card="1"]');
            if (card && isElVisible(card)) {
                var target = card.querySelector('button, a, [role="button"]') || card;
                try {
                    ['pointerdown', 'mousedown', 'pointerup', 'mouseup'].forEach(function(type) {
                        target.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, view: window }));
                    });
                } catch (e) {}
                target.click();
                if (target !== card) {
                    try { card.click(); } catch (e) {}
                }
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    private const val FOLLOW_TASK_MATCHER_JS = """
        function resolveClickableTaskRow(el) {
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
                    isForbiddenTaskText(ptl) ||
                    ptl.indexOf('top reward') !== -1 ||
                    ptl.indexOf('task in progress') !== -1 ||
                    ptl.indexOf('all networks') !== -1 ||
                    /tasks?\s*[•·]\s*@/.test(ptl)) {
                    break;
                }
                var occurrences = ptl.split('follow on instagram').length - 1;
                if (occurrences !== 1) break;
                if (hasForbiddenTaskIconBadge(par)) break;
                var pTag = (par.tagName || '').toLowerCase();
                var pRole = (par.getAttribute && (par.getAttribute('role') || '').toLowerCase()) || '';
                var isSemantic = (pTag === 'button' || pTag === 'a' || pRole === 'button');
                var isPointer = false;
                try {
                    isPointer = window.getComputedStyle(par).cursor === 'pointer';
                } catch (e) {}
                if (isSemantic) {
                    return par;
                }
                if (isPointer) {
                    bestRow = par;
                }
                cur = par;
            }
            return bestRow;
        }

        function findBestFollowRow(skippedHandles) {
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
            var totalFollowRows = 0;
            var skippedNonFollowRows = 0;
            var skippedSeenTops = [];
            var badSeenTops = [];
            for (var i = 0; i < nodes.length; i++) {
                var el = nodes[i];
                if (!isElVisible(el)) continue;
                if (el.closest && el.closest('[role="dialog"], [aria-modal="true"]')) continue;
                var insideBanner = false;
                var anc = el;
                for (var al = 0; al < 4 && anc && anc !== document.body; al++) {
                    var ar = anc.getBoundingClientRect();
                    if (ar.height > 220 && al > 0) break;
                    var at = (anc.innerText || '').toLowerCase();
                    if ((at.indexOf('task in progress') !== -1 && at.indexOf('continue') !== -1) ||
                        at.indexOf('हिन्दी') !== -1) {
                        insideBanner = true;
                        break;
                    }
                    anc = anc.parentElement;
                }
                if (insideBanner) continue;
                var r = el.getBoundingClientRect();
                if (r.width < 140 || r.height < 32 || r.height > 320) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                var txtL = txt.toLowerCase();
                if (isForbiddenInstagramTaskRow(el, txt)) {
                    var dupBad = false;
                    for (var bt = 0; bt < badSeenTops.length; bt++) {
                        if (Math.abs(badSeenTops[bt] - r.top) < 12) { dupBad = true; break; }
                    }
                    if (!dupBad) {
                        badSeenTops.push(r.top);
                        skippedNonFollowRows++;
                    }
                    continue;
                }
                if (!isStrictInstagramFollowRow(el, txt)) continue;
                var isDupTop = false;
                for (var st = 0; st < skippedSeenTops.length; st++) {
                    if (Math.abs(skippedSeenTops[st] - r.top) < 12) { isDupTop = true; break; }
                }
                if (!isDupTop) {
                    skippedSeenTops.push(r.top);
                    totalFollowRows++;
                }
                var rowHandles = txtL.match(/@[a-z0-9._]{2,40}/g) || [];
                var isRowSkipped = false;
                for (var rh = 0; rh < rowHandles.length; rh++) {
                    if (skipMap[rowHandles[rh]]) {
                        isRowSkipped = true;
                        break;
                    }
                }
                if (isRowSkipped) continue;
                var area = r.width * r.height;
                if (r.top < bestTop - 15 || (Math.abs(r.top - bestTop) <= 15 && area < bestArea)) {
                    bestTop = r.top;
                    bestArea = area;
                    best = el;
                }
            }
            return { best: resolveClickableTaskRow(best), totalFollowRows: totalFollowRows, skippedNonFollowRows: skippedNonFollowRows };
        }
    """

    // Target 3 Step 1: Find unskipped task row anywhere in DOM & scroll into center view immediately
    fun scrollToFirstFollowTaskScript(skippedUsernamesJson: String = "[]"): String = """
        (function() {
            $VISIBILITY_HELPER_JS
            $IG_TASK_FILTER_HELPER_JS
            $FOLLOW_TASK_MATCHER_JS
            var prev = document.querySelectorAll('[data-pr-target-row="1"]');
            for (var p = 0; p < prev.length; p++) {
                prev[p].removeAttribute('data-pr-target-row');
            }
            var skipped = $skippedUsernamesJson;
            var res = findBestFollowRow(skipped);
            var best = res.best;
            if (!best) {
                return JSON.stringify({
                    found: false,
                    allSkipped: res.totalFollowRows > 0,
                    totalFollowRows: res.totalFollowRows,
                    skippedNonFollowRows: res.skippedNonFollowRows,
                    text: ''
                });
            }
            best.setAttribute('data-pr-target-row', '1');
            best.scrollIntoView({ behavior: 'instant', block: 'center' });
            var txt = (best.innerText || '').replace(/\s+/g, ' ').trim();
            return JSON.stringify({
                found: true,
                allSkipped: false,
                totalFollowRows: res.totalFollowRows,
                skippedNonFollowRows: res.skippedNonFollowRows,
                text: txt.slice(0, 80)
            });
        })();
    """.trimIndent()

    // Target 3 Step 2 (called 150ms AFTER scroll settles): Read bounding rect + innerWidth/innerHeight
    val MEASURE_FIRST_FOLLOW_TASK = """
        (function() {
            $VISIBILITY_HELPER_JS
            $IG_TASK_FILTER_HELPER_JS
            $FOLLOW_TASK_MATCHER_JS
            var row = document.querySelector('[data-pr-target-row="1"]') || findBestFollowRow([]).best;
            if (!row) {
                return JSON.stringify({ found: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight, text: '' });
            }
            var txt = (row.innerText || '').replace(/\s+/g, ' ').trim();
            if (!isStrictInstagramFollowRow(row, txt)) {
                return JSON.stringify({ found: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight, text: '' });
            }
            var r = row.getBoundingClientRect();
            var safeTop = Math.max(r.top, 60);
            var safeBottom = Math.min(r.bottom, window.innerHeight - 76);
            var tapY = (safeBottom > safeTop + 10) ? ((safeTop + safeBottom) / 2) : (r.top + r.height / 2);
            return JSON.stringify({
                found: r.width > 0 && r.height > 0,
                x: r.left + r.width / 2,
                y: tapY,
                width: r.width,
                height: r.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight,
                text: txt.slice(0, 80)
            });
        })();
    """.trimIndent()

    val CLICK_FIRST_FOLLOW_TASK_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            $IG_TASK_FILTER_HELPER_JS
            $FOLLOW_TASK_MATCHER_JS
            var row = document.querySelector('[data-pr-target-row="1"]') || findBestFollowRow([]).best;
            if (row) {
                var txt = (row.innerText || '').replace(/\s+/g, ' ').trim();
                if (!isStrictInstagramFollowRow(row, txt)) {
                    return 'blocked_non_follow';
                }
                var target = row.querySelector('button, a, [role="button"]') || row;
                try {
                    ['pointerdown', 'mousedown', 'pointerup', 'mouseup'].forEach(function(type) {
                        target.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, view: window }));
                    });
                } catch (e) {}
                target.click();
                if (target !== row) {
                    try { row.click(); } catch (e) {}
                }
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    // Bottom pagination '>' (Next Page) button next to '<' and '1-6 of 89'
    val FIND_PAGINATION_NEXT_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            function isBtnEnabled(btn) {
                if (!btn) return false;
                if (btn.disabled === true || btn.hasAttribute('disabled')) return false;
                if (btn.getAttribute('aria-disabled') === 'true') return false;
                try {
                    var st = window.getComputedStyle(btn);
                    if (st.pointerEvents === 'none') return false;
                    if (parseFloat(st.opacity || '1') < 0.55) return false;
                    var svg = btn.querySelector('svg');
                    if (svg) {
                        var sst = window.getComputedStyle(svg);
                        if (parseFloat(sst.opacity || '1') < 0.55) return false;
                    }
                } catch (e) {}
                return true;
            }

            var rangeEl = null;
            var rangeMatch = null;
            var smallNodes = document.querySelectorAll('div, span, p');
            var bestArea = 99999999;
            for (var i = 0; i < smallNodes.length; i++) {
                var el = smallNodes[i];
                if (!isElVisible(el)) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                if (txt.length > 36) continue;
                var m = txt.match(/^\d+\s*[–-]\s*\d+\s+of\s+(\d+)$/i);
                if (m) {
                    var r = el.getBoundingClientRect();
                    var area = r.width * r.height;
                    if (area > 0 && area < bestArea) {
                        bestArea = area;
                        rangeEl = el;
                        rangeMatch = txt;
                    }
                }
            }

            if (rangeEl) {
                rangeEl.scrollIntoView({ behavior: 'instant', block: 'center' });
                var nums = rangeMatch.match(/(\d+)\s*[–-]\s*(\d+)\s+of\s+(\d+)/i);
                if (nums) {
                    var endIdx = parseInt(nums[2], 10) || 0;
                    var totalIdx = parseInt(nums[3], 10) || 0;
                    if (totalIdx > 0 && endIdx >= totalIdx) {
                        return JSON.stringify({ found: false, enabled: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
                    }
                }
            } else {
                try { window.scrollTo(0, document.body.scrollHeight); } catch (e) {}
            }

            var rr = rangeEl ? rangeEl.getBoundingClientRect() : null;
            var candidates = [];
            var btns = document.querySelectorAll('button, [role="button"], a');
            for (var j = 0; j < btns.length; j++) {
                var b = btns[j];
                if (!isElVisible(b)) continue;
                if (b.closest && b.closest('[role="dialog"]')) continue;
                var br = b.getBoundingClientRect();
                if (br.width < 26 || br.width > 96 || br.height < 26 || br.height > 96) continue;
                if (br.top > window.innerHeight * 0.86) continue;
                if (rr) {
                    if (Math.abs((br.top + br.height / 2) - (rr.top + rr.height / 2)) <= 44 && br.left >= rr.right - 10) {
                        candidates.push({ el: b, rect: br });
                    }
                } else {
                    var aria = (b.getAttribute('aria-label') || '').toLowerCase();
                    var bt = (b.innerText || '').trim();
                    if (aria.indexOf('next') !== -1 || bt === '>' || bt === '›') {
                        candidates.push({ el: b, rect: br });
                    }
                }
            }

            candidates.sort(function(a, b) { return a.rect.left - b.rect.left; });
            var nextBtn = null;
            for (var c = 0; c < candidates.length; c++) {
                var cand = candidates[c].el;
                var cAria = (cand.getAttribute('aria-label') || '').toLowerCase();
                var cTxt = (cand.innerText || '').trim();
                if (cAria.indexOf('next') !== -1 || cTxt === '>' || cTxt === '›') {
                    nextBtn = cand;
                    break;
                }
            }
            if (!nextBtn && candidates.length >= 2) {
                nextBtn = candidates[candidates.length - 1].el;
            }
            if (!nextBtn || !isBtnEnabled(nextBtn)) {
                return JSON.stringify({ found: false, enabled: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }

            nextBtn.scrollIntoView({ behavior: 'instant', block: 'center' });
            var nr = nextBtn.getBoundingClientRect();
            return JSON.stringify({
                found: true,
                enabled: true,
                scrolled: true,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    // Top-right × (SVG/close icon) button on the active modal/bottom-sheet
    val FIND_MODAL_CLOSE_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-close-btn="1"]');
            for (var p = 0; p < prev.length; p++) {
                prev[p].removeAttribute('data-pr-close-btn');
            }
            var bestBtn = null;
            var bestContainerArea = 99999999;
            var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], div, section');
            for (var i = 0; i < dialogs.length; i++) {
                var d = dialogs[i];
                if (d === document.body || d === document.documentElement) continue;
                if (!isElVisible(d)) continue;
                var dr = d.getBoundingClientRect();
                if (dr.width < 240 || dr.height < 180) continue;
                var dt = (d.innerText || '').toLowerCase();
                var isDialogAttr = d.getAttribute('role') === 'dialog' || d.getAttribute('aria-modal') === 'true';
                if (!isDialogAttr && dt.indexOf('my tasks') !== -1 && dt.indexOf('wallet') !== -1) continue;
                if (dt.indexOf('all places are taken') !== -1 ||
                    dt.indexOf('someone took the last place') !== -1 ||
                    dt.indexOf('your follows are being checked') !== -1 ||
                    dt.indexOf('we are checking the follows you have sent') !== -1 ||
                    dt.indexOf('you have another task in progress') !== -1 ||
                    dt.indexOf('then you can start this one') !== -1 ||
                    dt.indexOf('open that task') !== -1 ||
                    dt.indexOf('follow on instagram') !== -1 ||
                    dt.indexOf('custom comment') !== -1 ||
                    dt.indexOf('comment on instagram') !== -1 ||
                    dt.indexOf('like on instagram') !== -1 ||
                    dt.indexOf('copy the comment') !== -1 ||
                    dt.indexOf('paste the comment') !== -1) {
                    var btns = d.querySelectorAll('button, [role="button"], a, div, span');
                    var candidateBtn = null;
                    var candidateScore = -999999;
                    for (var j = 0; j < btns.length; j++) {
                        var b = btns[j];
                        if (!isElVisible(b)) continue;
                        var bTag = (b.tagName || '').toLowerCase();
                        var bRole = (b.getAttribute && (b.getAttribute('role') || '').toLowerCase()) || '';
                        var isSemantic = (bTag === 'button' || bTag === 'a' || bRole === 'button');
                        if (!isSemantic && b.querySelector('button, [role="button"], a')) continue;
                        var r = b.getBoundingClientRect();
                        if (r.width < 24 || r.width > 88 || r.height < 24 || r.height > 88) continue;
                        if (r.top >= dr.top - 10 && r.top < dr.top + 140 && r.left > dr.left + dr.width * 0.58) {
                            var bt = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                            if (bt === 'start' || bt === 'continue' || bt.indexOf('open that task') !== -1 || bt.indexOf('next task') !== -1 || bt.indexOf('check my follow') !== -1) continue;
                            var aria = (b.getAttribute('aria-label') || '').toLowerCase();
                            var hasSvg = !!b.querySelector('svg') && (isSemantic || b.children.length <= 2);
                            var isCloseText = (bt === '×' || bt === '✕' || bt === 'x' || bt === '✖');
                            var isCloseAria = (aria.indexOf('close') !== -1 || aria.indexOf('dismiss') !== -1);
                            if (hasSvg || isCloseAria || isCloseText) {
                                var sc = (isSemantic ? 10000 : 0) + (r.left - dr.left) - (r.top - dr.top);
                                if (sc > candidateScore) {
                                    candidateScore = sc;
                                    candidateBtn = b;
                                }
                            }
                        }
                    }
                    if (candidateBtn) {
                        var area = dr.width * dr.height;
                        if (area < bestContainerArea) {
                            bestContainerArea = area;
                            bestBtn = candidateBtn;
                        }
                    }
                }
            }
            if (!bestBtn) {
                return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }
            bestBtn.setAttribute('data-pr-close-btn', '1');
            var br = bestBtn.getBoundingClientRect();
            var didScroll = false;
            if (br.top < 10 || br.bottom > window.innerHeight - 10) {
                bestBtn.scrollIntoView({ behavior: 'instant', block: 'center' });
                didScroll = true;
            }
            var nr = bestBtn.getBoundingClientRect();
            return JSON.stringify({
                found: true,
                scrolled: didScroll,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val CLICK_MODAL_CLOSE_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btn = document.querySelector('[data-pr-close-btn="1"]');
            if (btn && isElVisible(btn)) {
                btn.click();
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    val IS_ANOTHER_TASK_MODAL_VISIBLE = """
        (function() {
            $VISIBILITY_HELPER_JS
            var els = document.querySelectorAll('[role="dialog"], [aria-modal="true"], div, section, button, [role="button"], p, h1, h2, h3, span');
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (!isElVisible(el)) continue;
                var t = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (!t || t.length > 900) continue;
                if (t.indexOf('you have another task in progress') !== -1 ||
                    t.indexOf('open that task') !== -1 ||
                    t.indexOf('finish "follow on instagram" or cancel it') !== -1) {
                    return 'open';
                }
            }
            return 'closed';
        })();
    """.trimIndent()

    fun scrollToTopForContinueScript(onlyIfBannerPresent: Boolean = false): String = """
        (function() {
            var bodyLower = ((document.body && document.body.innerText) ? document.body.innerText : '').toLowerCase();
            var hasBannerText = bodyLower.indexOf('task in progress') !== -1;
            if (${if (onlyIfBannerPresent) "true" else "false"} && !hasBannerText) {
                return 'no_banner';
            }
            try {
                var allScrolls = document.querySelectorAll('*');
                for (var s = 0; s < allScrolls.length; s++) {
                    var sc = allScrolls[s];
                    if (sc.scrollTop > 0 && sc.scrollHeight > sc.clientHeight) {
                        sc.scrollTop = 0;
                    }
                }
                window.scrollTo(0, 0);
            } catch (e) {}
            return hasBannerText ? 'has_banner' : 'no_banner';
        })();
    """.trimIndent()

    val PREPARE_CONTINUE_TASK_SCROLL = """
        (function() {
            $FIND_CONTINUE_BUTTON_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-continue-btn="1"]');
            for (var p = 0; p < prev.length; p++) {
                prev[p].removeAttribute('data-pr-continue-btn');
            }
            var target = findContinueButton(true);
            if (!target) {
                return 'not_found';
            }
            target.setAttribute('data-pr-continue-btn', '1');
            try {
                target.scrollIntoView({ behavior: 'instant', block: 'center' });
            } catch (e) {
                target.scrollIntoView(true);
            }
            return 'ready';
        })();
    """.trimIndent()

    val MEASURE_CONTINUE_TASK_COORDS = """
        (function() {
            $FIND_CONTINUE_BUTTON_HELPER_JS
            var target = document.querySelector('[data-pr-continue-btn="1"]') || findContinueButton(false);
            if (!target) {
                return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }
            var nr = target.getBoundingClientRect();
            return JSON.stringify({
                found: nr.width > 0 && nr.height > 0,
                scrolled: false,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val CLICK_CONTINUE_TASK_FALLBACK = """
        (function() {
            $FIND_CONTINUE_BUTTON_HELPER_JS
            var target = document.querySelector('[data-pr-continue-btn="1"]') || findContinueButton(false);
            if (target) {
                target.click();
                return 'clicked';
            }
            return 'not_found';
        })();
    """.trimIndent()

    // Full-screen "Task in progress" banner -> "Continue" button
    val FIND_CONTINUE_TASK_COORDS = """
        (function() {
            $FIND_CONTINUE_BUTTON_HELPER_JS
            var target = findContinueButton(true);
            if (!target) {
                return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }
            target.setAttribute('data-pr-continue-btn', '1');
            try {
                target.scrollIntoView({ behavior: 'instant', block: 'center' });
            } catch (e) {
                target.scrollIntoView(true);
            }
            var nr = target.getBoundingClientRect();
            return JSON.stringify({
                found: nr.width > 0 && nr.height > 0,
                scrolled: false,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    // Target 4a: Modal "Start • $..." button
    val FIND_START_BUTTON_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"], a');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 80 || r.height < 28) continue;
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim();
                var tl = t.toLowerCase();
                if (/^start\b/.test(tl) && (t.indexOf('$') !== -1 || tl === 'start' || tl === 'start task')) {
                    var didScroll = false;
                    if (r.top < 10 || r.bottom > window.innerHeight - 10) {
                        b.scrollIntoView({ behavior: 'instant', block: 'center' });
                        didScroll = true;
                    }
                    var nr = b.getBoundingClientRect();
                    return JSON.stringify({
                        found: true,
                        scrolled: didScroll,
                        x: nr.left + nr.width / 2,
                        y: nr.top + nr.height / 2,
                        width: nr.width,
                        height: nr.height,
                        innerWidth: window.innerWidth,
                        innerHeight: window.innerHeight
                    });
                }
            }
            return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    // Target 4b / 6b: Modal "Next task" button
    val FIND_NEXT_TASK_BUTTON_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"], a');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 80 || r.height < 28) continue;
                var tl = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (tl.indexOf('next task') !== -1) {
                    var didScroll = false;
                    if (r.top < 10 || r.bottom > window.innerHeight - 10) {
                        b.scrollIntoView({ behavior: 'instant', block: 'center' });
                        didScroll = true;
                    }
                    var nr = b.getBoundingClientRect();
                    return JSON.stringify({
                        found: true,
                        scrolled: didScroll,
                        x: nr.left + nr.width / 2,
                        y: nr.top + nr.height / 2,
                        width: nr.width,
                        height: nr.height,
                        innerWidth: window.innerWidth,
                        innerHeight: window.innerHeight
                    });
                }
            }
            return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    // Target 6a: Modal "Check my follow" button
    val FIND_CHECK_FOLLOW_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"], a');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 80 || r.height < 28) continue;
                var tl = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (tl.indexOf('check my follow') !== -1) {
                    var didScroll = false;
                    if (r.top < 10 || r.bottom > window.innerHeight - 10) {
                        b.scrollIntoView({ behavior: 'instant', block: 'center' });
                        didScroll = true;
                    }
                    var nr = b.getBoundingClientRect();
                    return JSON.stringify({
                        found: true,
                        scrolled: didScroll,
                        x: nr.left + nr.width / 2,
                        y: nr.top + nr.height / 2,
                        width: nr.width,
                        height: nr.height,
                        innerWidth: window.innerWidth,
                        innerHeight: window.innerHeight
                    });
                }
            }
            return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val FIND_CANCEL_OR_BROKEN_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"], a, span, div');
            var best = null;
            var bestArea = 99999999;
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                var tl = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (tl === 'link does not work') {
                    var area = r.width * r.height;
                    if (area < bestArea) {
                        bestArea = area;
                        best = b;
                    }
                }
            }
            if (best) {
                best.scrollIntoView({ behavior: 'instant', block: 'center' });
                var nr = best.getBoundingClientRect();
                return JSON.stringify({
                    found: true,
                    scrolled: true,
                    x: nr.left + nr.width / 2,
                    y: nr.top + nr.height / 2,
                    width: nr.width,
                    height: nr.height,
                    innerWidth: window.innerWidth,
                    innerHeight: window.innerHeight
                });
            }
            return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val INSPECT_INSTAGRAM_PROFILE = """
        (function() {
            $VISIBILITY_HELPER_JS
            var url = window.location.href || '';
            var path = window.location.pathname || '';
            var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
            var lower = bodyText.toLowerCase();

            var isLogin = path.indexOf('/accounts/login') !== -1 ||
                          !!document.querySelector('input[name="username"], input[name="password"]');

            var isRateLimited = lower.indexOf('try again later') !== -1 ||
                                lower.indexOf('action blocked') !== -1 ||
                                lower.indexOf('we restrict certain activity') !== -1 ||
                                lower.indexOf('confirm it\'s you') !== -1 ||
                                path.indexOf('/challenge') !== -1;

            var isUnavailable = lower.indexOf('sorry, this page isn\'t available') !== -1 ||
                                lower.indexOf('page isn\'t available') !== -1 ||
                                lower.indexOf('page not found') !== -1 ||
                                lower.indexOf('the link you followed may be broken') !== -1;

            var followState = 'loading';
            var bx = 0;
            var by = 0;
            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 50 || r.height < 24 || r.top < 0 || r.top > 900) continue;
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t === 'follow' || t === 'follow back') {
                    followState = 'follow';
                    bx = r.left + r.width / 2;
                    by = r.top + r.height / 2;
                    break;
                } else if (t === 'following' || t === 'requested') {
                    followState = 'following';
                }
            }

            return JSON.stringify({
                url: url,
                isLogin: isLogin,
                isRateLimited: isRateLimited,
                isUnavailable: isUnavailable,
                followState: followState,
                x: bx,
                y: by
            });
        })();
    """.trimIndent()

    // Target 5: Instagram Follow / Follow Back button coordinates (NEVER taps Following/Requested)
    val FIND_INSTAGRAM_FOLLOW_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 50 || r.height < 24 || r.top < 0 || r.top > 900) continue;
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t === 'follow' || t === 'follow back') {
                    var didScroll = false;
                    if (r.top < 20 || r.bottom > window.innerHeight - 20) {
                        b.scrollIntoView({ behavior: 'instant', block: 'center' });
                        didScroll = true;
                    }
                    var nr = b.getBoundingClientRect();
                    return JSON.stringify({
                        found: true,
                        scrolled: didScroll,
                        x: nr.left + nr.width / 2,
                        y: nr.top + nr.height / 2,
                        width: nr.width,
                        height: nr.height,
                        innerWidth: window.innerWidth,
                        innerHeight: window.innerHeight
                    });
                }
            }
            return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
        })();
    """.trimIndent()

    val FALLBACK_CLICK_INSTAGRAM_FOLLOW = """
        (function() {
            $VISIBILITY_HELPER_JS
            var btns = document.querySelectorAll('button, [role="button"]');
            for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                if (!isElVisible(b)) continue;
                var r = b.getBoundingClientRect();
                if (r.width < 50 || r.height < 24 || r.top < 0 || r.top > 900) continue;
                var t = (b.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t === 'follow' || t === 'follow back') {
                    b.click();
                    return 'clicked';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()

    // Bottom-left "Cancel task" text button inside an accidentally opened Like/Comment modal
    val FIND_CANCEL_TASK_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-cancel-task="1"]');
            for (var p = 0; p < prev.length; p++) {
                prev[p].removeAttribute('data-pr-cancel-task');
            }
            var nodes = document.querySelectorAll('button, [role="button"], a, span, div');
            var best = null;
            var bestScore = -99999999;
            for (var i = 0; i < nodes.length; i++) {
                var el = nodes[i];
                if (!isElVisible(el)) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt !== 'cancel task') continue;
                var r = el.getBoundingClientRect();
                if (r.width < 32 || r.width > 240 || r.height < 16 || r.height > 80) continue;
                var tag = (el.tagName || '').toLowerCase();
                var role = (el.getAttribute && (el.getAttribute('role') || '').toLowerCase()) || '';
                var isSemantic = (tag === 'button' || tag === 'a' || role === 'button') ? 1 : 0;
                // Prefer bottom-left clickable button
                var sc = (isSemantic * 50000) + (r.top * 10) - (r.left * 5) - (r.width * r.height * 0.1);
                if (sc > bestScore) {
                    bestScore = sc;
                    best = el;
                }
            }
            if (!best) {
                return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }
            best.setAttribute('data-pr-cancel-task', '1');
            var br = best.getBoundingClientRect();
            var didScroll = false;
            if (br.top < 10 || br.bottom > window.innerHeight - 10) {
                best.scrollIntoView({ behavior: 'instant', block: 'center' });
                didScroll = true;
            }
            var nr = best.getBoundingClientRect();
            return JSON.stringify({
                found: true,
                scrolled: didScroll,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val CLICK_CANCEL_TASK_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var el = document.querySelector('[data-pr-cancel-task="1"]');
            if (el && isElVisible(el)) {
                el.click();
                return 'clicked';
            }
            var nodes = document.querySelectorAll('button, [role="button"], a, span, div');
            for (var i = 0; i < nodes.length; i++) {
                var n = nodes[i];
                if (!isElVisible(n)) continue;
                var t = (n.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t === 'cancel task') {
                    n.click();
                    return 'clicked';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()

    // Confirmation button "Yes, cancel it" (strictly NEVER taps "Keep the task")
    val FIND_CONFIRM_CANCEL_YES_COORDS = """
        (function() {
            $VISIBILITY_HELPER_JS
            var prev = document.querySelectorAll('[data-pr-cancel-yes="1"]');
            for (var p = 0; p < prev.length; p++) {
                prev[p].removeAttribute('data-pr-cancel-yes');
            }
            var nodes = document.querySelectorAll('button, [role="button"], a, span, div');
            var best = null;
            var bestScore = -99999999;
            for (var i = 0; i < nodes.length; i++) {
                var el = nodes[i];
                if (!isElVisible(el)) continue;
                var txt = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (txt.indexOf('keep the task') !== -1) continue;
                if (txt !== 'yes, cancel it' && txt !== 'yes cancel it') continue;
                var r = el.getBoundingClientRect();
                if (r.width < 32 || r.width > 260 || r.height < 16 || r.height > 80) continue;
                var tag = (el.tagName || '').toLowerCase();
                var role = (el.getAttribute && (el.getAttribute('role') || '').toLowerCase()) || '';
                var isSemantic = (tag === 'button' || tag === 'a' || role === 'button') ? 1 : 0;
                var sc = (isSemantic * 50000) + (r.top * 10) - (r.width * r.height * 0.1);
                if (sc > bestScore) {
                    bestScore = sc;
                    best = el;
                }
            }
            if (!best) {
                return JSON.stringify({ found: false, scrolled: false, x: 0, y: 0, width: 0, height: 0, innerWidth: window.innerWidth, innerHeight: window.innerHeight });
            }
            best.setAttribute('data-pr-cancel-yes', '1');
            var br = best.getBoundingClientRect();
            var didScroll = false;
            if (br.top < 10 || br.bottom > window.innerHeight - 10) {
                best.scrollIntoView({ behavior: 'instant', block: 'center' });
                didScroll = true;
            }
            var nr = best.getBoundingClientRect();
            return JSON.stringify({
                found: true,
                scrolled: didScroll,
                x: nr.left + nr.width / 2,
                y: nr.top + nr.height / 2,
                width: nr.width,
                height: nr.height,
                innerWidth: window.innerWidth,
                innerHeight: window.innerHeight
            });
        })();
    """.trimIndent()

    val CLICK_CONFIRM_CANCEL_YES_FALLBACK = """
        (function() {
            $VISIBILITY_HELPER_JS
            var el = document.querySelector('[data-pr-cancel-yes="1"]');
            if (el && isElVisible(el)) {
                el.click();
                return 'clicked';
            }
            var nodes = document.querySelectorAll('button, [role="button"], a, span, div');
            for (var i = 0; i < nodes.length; i++) {
                var n = nodes[i];
                if (!isElVisible(n)) continue;
                var t = (n.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (t.indexOf('keep the task') !== -1) continue;
                if (t === 'yes, cancel it' || t === 'yes cancel it') {
                    n.click();
                    return 'clicked';
                }
            }
            return 'not_found';
        })();
    """.trimIndent()
}
