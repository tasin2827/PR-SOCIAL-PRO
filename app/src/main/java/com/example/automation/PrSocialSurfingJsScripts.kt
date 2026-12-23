package com.example.automation

object PrSocialSurfingJsScripts {

    /**
     * Inspects surfMainWebView to determine the exact pr.social Surfing state:
     * - "runner": Surfing task page with circular timer badge + "Open the video/website/site" button
     * - "dashboard": Surfing dashboard containing "EARNED FROM SURFING" or "Start surfing" button
     * - "bottom_sheet": "Networks" ("Choose where to work") bottom-sheet modal open (even if Surfing is below the fold)
     * - "end_of_list": Surfing runner/list showing "This is the end of the list" or 0 sites waiting
     * - "tasks_list": Main /tasks page with top horizontal category strip
     * - "login": Login/Sign-in prompt detected
     * - "captcha": Cloudflare/reCAPTCHA/hCaptcha challenge detected
     */
    const val INSPECT_SURF_PAGE = """
        (function() {
            try {
                var href = (window.location.href || '').toLowerCase();
                var body = document.body;
                var bodyText = body ? (body.innerText || '') : '';
                var lowerText = bodyText.toLowerCase();

                var isCaptcha = false;
                if (
                    document.querySelector('iframe[src*="recaptcha"], iframe[src*="hcaptcha"], iframe[src*="challenges.cloudflare.com"], .cf-turnstile') ||
                    /verify you are human|checking your browser|just a moment\.\.\./i.test(lowerText)
                ) {
                    isCaptcha = true;
                }

                var isLogin = false;
                if (
                    (href.includes('/login') || href.includes('/signin') || href.includes('/sign-in') || href.includes('/auth')) ||
                    (!!document.querySelector('input[type="password"]') && !lowerText.includes('start surfing') && !lowerText.includes('open the '))
                ) {
                    isLogin = true;
                }

                // Extract USD balance from top bar (e.g. "$0.1234")
                var balance = '';
                var balCandidates = document.querySelectorAll('a, button, div, span');
                for (var bi = 0; bi < balCandidates.length; bi++) {
                    var bel = balCandidates[bi];
                    if (bel.children.length > 2) continue;
                    var br = bel.getBoundingClientRect();
                    if (br.width <= 0 || br.height <= 0 || br.top > 140) continue;
                    var bt = (bel.innerText || '').trim();
                    if (/^\$\d+(?:\.\d{1,6})?$/.test(bt)) {
                        balance = bt;
                        break;
                    }
                }

                // Extract reward on current surfing task card (e.g. "+$0.0005" or "$0.0005")
                var reward = 0;
                var rewardCandidates = document.querySelectorAll('div, span, p, strong, b');
                for (var ri = 0; ri < rewardCandidates.length; ri++) {
                    var rel = rewardCandidates[ri];
                    if (rel.children.length > 1) continue;
                    var rr = rel.getBoundingClientRect();
                    if (rr.width <= 0 || rr.height <= 0 || rr.top < 70) continue;
                    var rt = (rel.innerText || '').trim();
                    var rm = rt.match(/^\+?\s*\$\s*(\d+(?:\.\d{1,6})?)$/);
                    if (rm) {
                        var val = parseFloat(rm[1]);
                        if (!isNaN(val) && val > 0 && val < 1.0) {
                            reward = val;
                            break;
                        }
                    }
                }

                // Detect "Networks" ("Choose where to work") bottom-sheet modal (do NOT require Surfing inside viewport)
                var hasNetworksModal = lowerText.includes('choose where to work') ||
                    (lowerText.includes('networks') && lowerText.includes('all networks') && lowerText.includes('your networks'));

                // Detect Surfing row ("Surfing" + "Visits to websites") anywhere in DOM (no viewport filter)
                var hasSurfingRow = false;
                var rows = document.querySelectorAll('a, button, div[role="button"], li, div');
                for (var sri = 0; sri < rows.length; sri++) {
                    var row = rows[sri];
                    var rText = (row.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (rText.length > 120) continue;
                    if (rText.includes('surfing') && rText.includes('visits to websites')) {
                        hasSurfingRow = true;
                        break;
                    }
                }

                // Detect "Start surfing" button
                var hasStartSurfing = false;
                var allButtons = document.querySelectorAll('button, a, div[role="button"]');
                for (var si = 0; si < allButtons.length; si++) {
                    var sb = allButtons[si];
                    var sr = sb.getBoundingClientRect();
                    if (sr.width < 60 || sr.height < 24) continue;
                    var st = (sb.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (st === 'start surfing' || st.includes('start surfing')) {
                        hasStartSurfing = true;
                        break;
                    }
                }

                // Detect primary "Open ..." task button on Surfing runner
                var openLabel = '';
                var openHref = '';
                for (var oi = 0; oi < allButtons.length; oi++) {
                    var ob = allButtons[oi];
                    var or = ob.getBoundingClientRect();
                    if (or.width < 80 || or.height < 28 || or.top < 60) continue;
                    var ot = (ob.innerText || '').replace(/\s+/g, ' ').trim();
                    var otl = ot.toLowerCase();
                    if (
                        otl.startsWith('open the video') ||
                        otl.startsWith('open video') ||
                        otl.startsWith('open the website') ||
                        otl.startsWith('open website') ||
                        otl.startsWith('open the site') ||
                        otl.startsWith('open site') ||
                        otl.startsWith('open ')
                    ) {
                        if (otl.includes('profile') || otl.includes('post') || otl.includes('instagram')) {
                            continue;
                        }
                        openLabel = ot;
                        if (ob.tagName === 'A' && ob.href && /^https?:\/\//i.test(ob.href)) {
                            openHref = ob.href;
                        }
                        break;
                    }
                }

                // Fallback destination URL extraction from task card links/text if openHref is empty
                var destinationUrl = openHref;
                if (!destinationUrl) {
                    var links = document.querySelectorAll('a[href^="http"]');
                    for (var li = 0; li < links.length; li++) {
                        var lh = links[li].href || '';
                        var lhl = lh.toLowerCase();
                        if (
                            !lhl.includes('pr.social') &&
                            !lhl.includes('instagram.com') &&
                            !lhl.includes('t.me') &&
                            !lhl.includes('telegram.') &&
                            links[li].getBoundingClientRect().top > 80
                        ) {
                            destinationUrl = lh;
                            break;
                        }
                    }
                }
                if (!destinationUrl) {
                    var urlMatch = bodyText.match(/https?:\/\/(?!pr\.social)[^\s"'<>)]+/i);
                    if (urlMatch) {
                        destinationUrl = urlMatch[0];
                    }
                }

                // Detect bottom circular timer badge (numeric seconds e.g. 45, 30, 15)
                var surfSeconds = 0;
                var timerCandidates = document.querySelectorAll('div, span, p, strong, b, text');
                var bestTimerTop = -1;
                for (var ti = 0; ti < timerCandidates.length; ti++) {
                    var tel = timerCandidates[ti];
                    if (tel.children && tel.children.length > 1) continue;
                    var tr = tel.getBoundingClientRect();
                    if (tr.width < 18 || tr.width > 120 || tr.height < 18 || tr.height > 120 || tr.top < 120) continue;
                    var tt = (tel.textContent || tel.innerText || '').trim();
                    var tm = tt.match(/^(\d{1,3})\s*(?:s|sec|secs|seconds?)?$/i);
                    if (!tm) continue;
                    var secVal = parseInt(tm[1], 10);
                    if (isNaN(secVal) || secVal < 5 || secVal > 180) continue;
                    var isRound = false;
                    try {
                        var cs = window.getComputedStyle(tel);
                        var brRadius = parseFloat(cs.borderTopLeftRadius || '0');
                        isRound = brRadius >= 12 || (cs.borderRadius && cs.borderRadius.includes('50%'));
                        if (!isRound && tel.parentElement) {
                            var pcs = window.getComputedStyle(tel.parentElement);
                            var pbr = parseFloat(pcs.borderTopLeftRadius || '0');
                            isRound = pbr >= 12 || (pcs.borderRadius && pcs.borderRadius.includes('50%'));
                        }
                    } catch (e) {}
                    var inBottomHalf = tr.top > (window.innerHeight || 700) * 0.5;
                    var nearSvgCircle = !!(tel.closest && tel.closest('div') && tel.closest('div').querySelector('svg circle'));
                    if (isRound || inBottomHalf || nearSvgCircle) {
                        if (tr.top >= bestTimerTop) {
                            bestTimerTop = tr.top;
                            surfSeconds = secVal;
                        }
                    }
                }

                // Detect rightmost overflow category card (+24, +25, ..., •••) — wide top range to handle promo banners
                var hasOverflowCard = false;
                var topCards = document.querySelectorAll('button, a, div[role="button"], div, span');
                for (var ci = 0; ci < topCards.length; ci++) {
                    var card = topCards[ci];
                    if (card.children && card.children.length > 4) continue;
                    var cr = card.getBoundingClientRect();
                    if (cr.top < 40 || cr.top > 560 || cr.width < 26 || cr.width > 130 || cr.height < 26 || cr.height > 130) continue;
                    var ct = (card.innerText || '').replace(/\s+/g, ' ').trim();
                    if (/\+\d+/.test(ct) || ct === '...' || ct === '•••' || ct === '···') {
                        if (ct.length <= 12) {
                            hasOverflowCard = true;
                            break;
                        }
                    }
                }

                var isEndOfList =
                    lowerText.includes('this is the end of the list') ||
                    lowerText.includes('no more websites') ||
                    lowerText.includes('no sites available') ||
                    lowerText.includes('no surfing tasks') ||
                    /0\s+sites?\s+(left|waiting|available)/i.test(lowerText) ||
                    /all\s+done\s+for\s+now/i.test(lowerText);

                var isDashboard = lowerText.includes('earned from surfing') || hasStartSurfing;

                var screen = 'tasks_list';
                if (isCaptcha) {
                    screen = 'captcha';
                } else if (isLogin) {
                    screen = 'login';
                } else if (hasNetworksModal || hasSurfingRow) {
                    screen = 'bottom_sheet';
                } else if (openLabel.length > 0 && !isEndOfList) {
                    screen = 'runner';
                } else if (isDashboard) {
                    screen = 'dashboard';
                } else if (isEndOfList) {
                    screen = 'end_of_list';
                }

                return JSON.stringify({
                    screen: screen,
                    href: window.location.href || '',
                    isLogin: isLogin,
                    isCaptcha: isCaptcha,
                    balance: balance,
                    reward: reward,
                    surfSeconds: surfSeconds,
                    openLabel: openLabel,
                    destinationUrl: destinationUrl,
                    hasOverflowCard: hasOverflowCard,
                    hasNetworksModal: hasNetworksModal,
                    hasSurfingRow: hasSurfingRow,
                    hasStartSurfing: hasStartSurfing,
                    isEndOfList: isEndOfList
                });
            } catch (e) {
                return JSON.stringify({ screen: 'error', error: String(e) });
            }
        })();
    """

    /**
     * Finds the far-right overflow card (+24, +25, ..., •••) in the top horizontal category strip.
     * Supports promo banners above the strip that shift the pill down to y <= 560.
     */
    const val FIND_OVERFLOW_CATEGORY_COORDS = """
        (function() {
            try {
                var best = null;
                var bestRight = -1;
                var nodes = document.querySelectorAll('button, a, div[role="button"], div, span');
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    if (el.children && el.children.length > 4) continue;
                    var r = el.getBoundingClientRect();
                    if (r.top < 40 || r.top > 560 || r.width < 26 || r.width > 130 || r.height < 26 || r.height > 130) continue;
                    var t = (el.innerText || '').replace(/\s+/g, ' ').trim();
                    if (t.length > 12) continue;
                    if (/^\+\d+$/.test(t) || /\.\.\.\s*\+\d+/.test(t) || /•••\s*\+\d+/.test(t) || t === '...' || t === '•••' || t === '···') {
                        var scoreRight = r.right + (r.width >= 48 ? 20 : 0);
                        if (scoreRight > bestRight) {
                            bestRight = scoreRight;
                            best = { el: el, label: t };
                        }
                    }
                }
                if (!best) return null;
                var target = best.el.closest('button, a, div[role="button"]') || best.el;
                try { target.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'end' }); } catch (e) {}
                var r2 = target.getBoundingClientRect();
                return JSON.stringify({
                    x: r2.left + r2.width / 2,
                    y: r2.top + r2.height / 2,
                    w: r2.width,
                    h: r2.height,
                    iw: window.innerWidth || 0,
                    ih: window.innerHeight || 0,
                    label: best.label
                });
            } catch (e) {
                return null;
            }
        })();
    """

    /**
     * Scrolls the scrollable container inside the "Networks" bottom-sheet modal down by 400px
     * to reveal lazy-rendered or below-the-fold rows like "Surfing / Visits to websites".
     */
    const val SCROLL_NETWORKS_MODAL_DOWN = """
        (function() {
            try {
                var best = null;
                var bestScore = -1;
                var nodes = document.querySelectorAll('div, section, ul, main');
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    if (el.scrollHeight <= el.clientHeight + 20) continue;
                    var cs = window.getComputedStyle(el);
                    var oy = cs.overflowY || '';
                    if (oy !== 'auto' && oy !== 'scroll' && oy !== 'overlay') continue;
                    var r = el.getBoundingClientRect();
                    if (r.width < 200 || r.height < 120) continue;
                    var txt = (el.innerText || '').toLowerCase();
                    var score = 0;
                    if (txt.includes('choose where to work') || txt.includes('networks')) score += 1000;
                    if (txt.includes('your networks') || txt.includes('link an account')) score += 500;
                    score += el.scrollHeight;
                    if (score > bestScore) {
                        bestScore = score;
                        best = el;
                    }
                }
                if (best) {
                    var before = best.scrollTop;
                    best.scrollTop = before + 400;
                    return JSON.stringify({ scrolled: true, before: before, after: best.scrollTop, max: best.scrollHeight });
                }
                window.scrollBy(0, 400);
                return JSON.stringify({ scrolled: true, fallbackWindow: true });
            } catch (e) {
                return JSON.stringify({ scrolled: false, error: String(e) });
            }
        })();
    """

    /**
     * Scrolls the "Surfing" / "Visits to websites" row into center view inside the Networks modal
     * WITHOUT requiring it to be inside the initial viewport.
     * Call getBoundingClientRect() freshly via FIND_SURFING_SHEET_ROW_COORDS after a ~200ms wait.
     */
    const val SCROLL_SURFING_ROW_INTO_VIEW = """
        (function() {
            try {
                var best = null;
                var bestArea = 1e12;
                var nodes = document.querySelectorAll('a, button, div[role="button"], li, div');
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    var t = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (t.length > 140) continue;
                    if (t.includes('surfing') && t.includes('visits to websites')) {
                        var r = el.getBoundingClientRect();
                        var area = Math.max(1, r.width * r.height);
                        if (area < bestArea) {
                            bestArea = area;
                            best = el;
                        }
                    }
                }
                if (!best) return 'not_found';
                var clickable = best.closest('a, button, div[role="button"]') || best;
                clickable.scrollIntoView({ behavior: 'instant', block: 'center' });
                return 'scrolled';
            } catch (e) {
                return 'error';
            }
        })();
    """

    /**
     * Reads fresh bounding rect for the "Surfing" ("Visits to websites") row inside the Networks modal.
     */
    const val FIND_SURFING_SHEET_ROW_COORDS = """
        (function() {
            try {
                var best = null;
                var bestArea = 1e12;
                var nodes = document.querySelectorAll('a, button, div[role="button"], li, div');
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    var t = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (t.length > 140) continue;
                    if (t.includes('surfing') && t.includes('visits to websites')) {
                        var r = el.getBoundingClientRect();
                        if (r.width < 100 || r.height < 32) continue;
                        var area = r.width * r.height;
                        if (area < bestArea) {
                            bestArea = area;
                            best = el;
                        }
                    }
                }
                if (!best) return null;
                var target = best.closest('a, button, div[role="button"]') || best;
                var r2 = target.getBoundingClientRect();
                if (r2.width <= 0 || r2.height <= 0) return null;
                return JSON.stringify({
                    x: r2.left + r2.width / 2,
                    y: r2.top + r2.height / 2,
                    w: r2.width,
                    h: r2.height,
                    iw: window.innerWidth || 0,
                    ih: window.innerHeight || 0
                });
            } catch (e) {
                return null;
            }
        })();
    """

    /**
     * Finds the "Start surfing" button on the Surfing dashboard / tools page.
     */
    const val FIND_START_SURFING_BUTTON_COORDS = """
        (function() {
            try {
                var nodes = document.querySelectorAll('button, a, div[role="button"]');
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    var r = el.getBoundingClientRect();
                    if (r.width < 60 || r.height < 28) continue;
                    var t = (el.innerText || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (t === 'start surfing' || t.includes('start surfing')) {
                        try { el.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (e) {}
                        var r2 = el.getBoundingClientRect();
                        return JSON.stringify({
                            x: r2.left + r2.width / 2,
                            y: r2.top + r2.height / 2,
                            w: r2.width,
                            h: r2.height,
                            iw: window.innerWidth || 0,
                            ih: window.innerHeight || 0
                        });
                    }
                }
                return null;
            } catch (e) {
                return null;
            }
        })();
    """

    /**
     * Scrolls the primary "Open ..." task button ("Open the video", "Open the website", "Open site") into center view.
     * Searches both the main document and any same-origin iframe.contentDocument.
     */
    const val SCROLL_OPEN_TASK_INTO_VIEW = """
        (function() {
            try {
                function matchesOpenLabel(text) {
                    var tl = (text || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (!tl || tl.length > 48) return false;
                    if (tl.includes('profile') || tl.includes('post') || tl.includes('instagram')) return false;
                    return (
                        tl.startsWith('open the video') ||
                        tl.startsWith('open video') ||
                        tl.startsWith('open the website') ||
                        tl.startsWith('open website') ||
                        tl.startsWith('open the site') ||
                        tl.startsWith('open site') ||
                        tl.startsWith('open ')
                    );
                }
                function searchDoc(doc) {
                    if (!doc) return false;
                    var nodes = doc.querySelectorAll('button, a, [role="button"], div');
                    var best = null;
                    var bestArea = 1e12;
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        var r = el.getBoundingClientRect();
                        if (r.width < 80 || r.height < 28 || r.height > 120 || r.top < 20) continue;
                        if (!matchesOpenLabel(el.innerText)) continue;
                        var area = r.width * r.height;
                        if (area < bestArea) {
                            bestArea = area;
                            best = el;
                        }
                    }
                    if (!best) return false;
                    var target = best.closest('button, a, [role="button"]') || best;
                    target.scrollIntoView({ behavior: 'instant', block: 'center' });
                    return true;
                }
                if (searchDoc(document)) return 'scrolled';
                var iframes = document.querySelectorAll('iframe');
                for (var f = 0; f < iframes.length; f++) {
                    try {
                        var idoc = iframes[f].contentDocument;
                        if (searchDoc(idoc)) {
                            iframes[f].scrollIntoView({ behavior: 'instant', block: 'center' });
                            return 'scrolled_iframe';
                        }
                    } catch (e) {}
                }
                return 'not_found';
            } catch (e) {
                return 'error';
            }
        })();
    """

    /**
     * Finds fresh bounding coordinates (including iframe viewport offset) of the primary "Open ..." button
     * across both main document and same-origin iframes.
     */
    const val FIND_OPEN_TASK_BUTTON_COORDS = """
        (function() {
            try {
                function matchesOpenLabel(text) {
                    var tl = (text || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (!tl || tl.length > 48) return false;
                    if (tl.includes('profile') || tl.includes('post') || tl.includes('instagram')) return false;
                    return (
                        tl.startsWith('open the video') ||
                        tl.startsWith('open video') ||
                        tl.startsWith('open the website') ||
                        tl.startsWith('open website') ||
                        tl.startsWith('open the site') ||
                        tl.startsWith('open site') ||
                        tl.startsWith('open ')
                    );
                }
                function findInDoc(doc, offsetX, offsetY) {
                    if (!doc) return null;
                    var nodes = doc.querySelectorAll('button, a, [role="button"], div');
                    var best = null;
                    var bestArea = 1e12;
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        var r = el.getBoundingClientRect();
                        if (r.width < 80 || r.height < 28 || r.height > 120 || r.top < 10) continue;
                        var t = (el.innerText || '').replace(/\s+/g, ' ').trim();
                        if (!matchesOpenLabel(t)) continue;
                        var area = r.width * r.height;
                        if (area < bestArea) {
                            bestArea = area;
                            best = el;
                        }
                    }
                    if (!best) return null;
                    var target = best.closest('button, a, [role="button"]') || best;
                    var r2 = target.getBoundingClientRect();
                    var href = '';
                    if (target.tagName === 'A' && target.href && /^https?:\/\//i.test(target.href)) {
                        href = target.href;
                    } else if (target.getAttribute) {
                        var du = target.getAttribute('data-url') || target.getAttribute('data-href') || target.getAttribute('href') || '';
                        if (/^https?:\/\//i.test(du)) href = du;
                    }
                    return {
                        x: offsetX + r2.left + r2.width / 2,
                        y: offsetY + r2.top + r2.height / 2,
                        w: r2.width,
                        h: r2.height,
                        iw: window.innerWidth || 0,
                        ih: window.innerHeight || 0,
                        label: (target.innerText || '').replace(/\s+/g, ' ').trim(),
                        href: href
                    };
                }
                var res = findInDoc(document, 0, 0);
                if (res) return JSON.stringify(res);
                var iframes = document.querySelectorAll('iframe');
                for (var f = 0; f < iframes.length; f++) {
                    try {
                        var fr = iframes[f].getBoundingClientRect();
                        var idoc = iframes[f].contentDocument;
                        var fRes = findInDoc(idoc, fr.left, fr.top);
                        if (fRes) return JSON.stringify(fRes);
                    } catch (e) {}
                }
                return null;
            } catch (e) {
                return null;
            }
        })();
    """

    const val CLICK_OPEN_TASK_FALLBACK = """
        (function() {
            try {
                function matchesOpenLabel(text) {
                    var tl = (text || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (!tl || tl.length > 48) return false;
                    if (tl.includes('profile') || tl.includes('post') || tl.includes('instagram')) return false;
                    return (
                        tl.startsWith('open the video') ||
                        tl.startsWith('open video') ||
                        tl.startsWith('open the website') ||
                        tl.startsWith('open website') ||
                        tl.startsWith('open the site') ||
                        tl.startsWith('open site') ||
                        tl.startsWith('open ')
                    );
                }
                function clickInDoc(doc) {
                    if (!doc) return '';
                    var nodes = doc.querySelectorAll('button, a, [role="button"], div');
                    var best = null;
                    var bestArea = 1e12;
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        var r = el.getBoundingClientRect();
                        if (r.width < 80 || r.height < 28 || r.height > 120 || r.top < 10) continue;
                        if (!matchesOpenLabel(el.innerText)) continue;
                        var area = r.width * r.height;
                        if (area < bestArea) {
                            bestArea = area;
                            best = el;
                        }
                    }
                    if (!best) return '';
                    var target = best.closest('button, a, [role="button"]') || best;
                    var href = (target.tagName === 'A' && target.href && /^https?:\/\//i.test(target.href)) ? target.href : '';
                    target.click();
                    return href || 'clicked';
                }
                var c = clickInDoc(document);
                if (c) return c;
                var iframes = document.querySelectorAll('iframe');
                for (var f = 0; f < iframes.length; f++) {
                    try {
                        var fc = clickInDoc(iframes[f].contentDocument);
                        if (fc) return fc;
                    } catch (e) {}
                }
                return 'none';
            } catch (e) {
                return 'error';
            }
        })();
    """

    /**
     * Dynamic visibility simulator for surfMainWebView:
     * When the video/website tab opens in surfViewerWebView, pr.social requires its own tab
     * to appear hidden/blurred so its countdown ticks instead of displaying "Timer paused".
     */
    const val SET_SURF_MAIN_HIDDEN_JS = """
        (function() {
            try {
                window.__prSurfFakeHidden = true;
                if (!window.__prSurfVisInstalled) {
                    window.__prSurfVisInstalled = true;
                    try {
                        Object.defineProperty(document, 'hidden', {
                            configurable: true,
                            get: function() { return !!window.__prSurfFakeHidden; }
                        });
                    } catch (e) {}
                    try {
                        Object.defineProperty(document, 'webkitHidden', {
                            configurable: true,
                            get: function() { return !!window.__prSurfFakeHidden; }
                        });
                    } catch (e) {}
                    try {
                        Object.defineProperty(document, 'visibilityState', {
                            configurable: true,
                            get: function() { return window.__prSurfFakeHidden ? 'hidden' : 'visible'; }
                        });
                    } catch (e) {}
                    try {
                        document.hasFocus = function() { return !window.__prSurfFakeHidden; };
                    } catch (e) {}
                }
                try { window.dispatchEvent(new Event('blur')); } catch (e) {}
                try { document.dispatchEvent(new Event('visibilitychange')); } catch (e) {}
                try { document.dispatchEvent(new Event('webkitvisibilitychange')); } catch (e) {}
                return 'hidden';
            } catch (e) {
                return 'error';
            }
        })();
    """

    /**
     * Switches surfMainWebView back to simulated foreground when returning from the watched tab.
     */
    const val SET_SURF_MAIN_VISIBLE_JS = """
        (function() {
            try {
                window.__prSurfFakeHidden = false;
                if (!window.__prSurfVisInstalled) {
                    window.__prSurfVisInstalled = true;
                    try {
                        Object.defineProperty(document, 'hidden', {
                            configurable: true,
                            get: function() { return !!window.__prSurfFakeHidden; }
                        });
                    } catch (e) {}
                    try {
                        Object.defineProperty(document, 'webkitHidden', {
                            configurable: true,
                            get: function() { return !!window.__prSurfFakeHidden; }
                        });
                    } catch (e) {}
                    try {
                        Object.defineProperty(document, 'visibilityState', {
                            configurable: true,
                            get: function() { return window.__prSurfFakeHidden ? 'hidden' : 'visible'; }
                        });
                    } catch (e) {}
                    try {
                        document.hasFocus = function() { return !window.__prSurfFakeHidden; };
                    } catch (e) {}
                }
                try { document.dispatchEvent(new Event('visibilitychange')); } catch (e) {}
                try { document.dispatchEvent(new Event('webkitvisibilitychange')); } catch (e) {}
                try { window.dispatchEvent(new Event('focus')); } catch (e) {}
                return 'visible';
            } catch (e) {
                return 'error';
            }
        })();
    """

    /**
     * Keeps surfViewerWebView (the opened YouTube / website tab) reporting visible & focused.
     */
    const val SET_SURF_VIEWER_VISIBLE_JS = """
        (function() {
            try {
                if (!window.__prSurfViewerVisInstalled) {
                    window.__prSurfViewerVisInstalled = true;
                    try {
                        Object.defineProperty(document, 'hidden', {
                            configurable: true,
                            get: function() { return false; }
                        });
                    } catch (e) {}
                    try {
                        Object.defineProperty(document, 'webkitHidden', {
                            configurable: true,
                            get: function() { return false; }
                        });
                    } catch (e) {}
                    try {
                        Object.defineProperty(document, 'visibilityState', {
                            configurable: true,
                            get: function() { return 'visible'; }
                        });
                    } catch (e) {}
                    try {
                        document.hasFocus = function() { return true; };
                    } catch (e) {}
                }
                return 'viewer_visible';
            } catch (e) {
                return 'error';
            }
        })();
    """

    /**
     * Silently polls surfMainWebView's bottom circular timer badge & status text while surfViewerWebView is active.
     */
    const val INSPECT_SURF_TIMER_STATUS = """
        (function() {
            try {
                var bodyText = document.body ? (document.body.innerText || '') : '';
                var lowerText = bodyText.toLowerCase();

                var remainingBadgeSec = -1;
                var bestTop = -1;
                var nodes = document.querySelectorAll('div, span, p, strong, b, text');
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    if (el.children && el.children.length > 1) continue;
                    var r = el.getBoundingClientRect();
                    if (r.width < 18 || r.width > 120 || r.height < 18 || r.height > 120 || r.top < 120) continue;
                    var t = (el.textContent || el.innerText || '').trim();
                    var m = t.match(/^(\d{1,3})\s*(?:s|sec)?$/i);
                    if (!m) continue;
                    var v = parseInt(m[1], 10);
                    if (isNaN(v) || v < 0 || v > 180) continue;
                    var isRound = false;
                    try {
                        var cs = window.getComputedStyle(el);
                        var rad = parseFloat(cs.borderTopLeftRadius || '0');
                        isRound = rad >= 12 || (cs.borderRadius && cs.borderRadius.includes('50%'));
                        if (!isRound && el.parentElement) {
                            var pcs = window.getComputedStyle(el.parentElement);
                            var prad = parseFloat(pcs.borderTopLeftRadius || '0');
                            isRound = prad >= 12 || (pcs.borderRadius && pcs.borderRadius.includes('50%'));
                        }
                    } catch (e) {}
                    var inBottom = r.top > (window.innerHeight || 700) * 0.5;
                    if (isRound || inBottom) {
                        if (r.top >= bestTop) {
                            bestTop = r.top;
                            remainingBadgeSec = v;
                        }
                    }
                }

                var isPaused = lowerText.includes('timer paused');
                var isNotStarted = lowerText.includes('not started yet');
                var isEndOfList = lowerText.includes('this is the end of the list') ||
                    lowerText.includes('no more websites');
                var hasOpenBtn = lowerText.includes('open the video') ||
                    lowerText.includes('open the website') ||
                    lowerText.includes('open the site') ||
                    lowerText.includes('open video') ||
                    lowerText.includes('open website');
                var isDoneText = lowerText.includes('time is up') ||
                    lowerText.includes('completed') ||
                    lowerText.includes('earned') ||
                    lowerText.includes('claim') ||
                    lowerText.includes('credited') ||
                    lowerText.includes('next video') ||
                    lowerText.includes('next website');

                var balance = '';
                var bNodes = document.querySelectorAll('a, button, div, span');
                for (var bi = 0; bi < bNodes.length; bi++) {
                    var bel = bNodes[bi];
                    if (bel.children && bel.children.length > 2) continue;
                    var br = bel.getBoundingClientRect();
                    if (br.width <= 0 || br.height <= 0 || br.top > 140) continue;
                    var bt = (bel.innerText || '').trim();
                    if (/^\$\d+(?:\.\d{1,6})?$/.test(bt)) {
                        balance = bt;
                        break;
                    }
                }

                return JSON.stringify({
                    remainingBadgeSec: remainingBadgeSec,
                    isPaused: isPaused,
                    isNotStarted: isNotStarted,
                    isEndOfList: isEndOfList,
                    hasOpenBtn: hasOpenBtn,
                    isDoneText: isDoneText,
                    balance: balance
                });
            } catch (e) {
                return JSON.stringify({ remainingBadgeSec: -1, isPaused: false, isNotStarted: false });
            }
        })();
    """

    /**
     * YouTube auto-play & skip-ad helper executed every 500ms inside surfViewerWebView when URL is youtube.com / youtu.be.
     */
    const val YOUTUBE_AUTO_PLAY_AND_SKIP_AD_JS = """
        (function() {
            try {
                // Skip ads whenever .ad-showing or skip buttons exist
                var isAdShowing = !!document.querySelector('.ad-showing, .ytp-ad-player-overlay');
                var skipSelectors = [
                    '.ytp-skip-ad-button',
                    '.ytp-ad-skip-button-modern',
                    '.ytp-ad-skip-button',
                    'button.ytp-skip-ad-button',
                    'button[aria-label*="Skip"]',
                    '.ytp-ad-skip-button-slot button'
                ];
                for (var s = 0; s < skipSelectors.length; s++) {
                    var sb = document.querySelector(skipSelectors[s]);
                    if (sb) {
                        sb.click();
                    }
                }
                if (isAdShowing) {
                    var buttons = document.querySelectorAll('button, div[role="button"]');
                    for (var b = 0; b < buttons.length; b++) {
                        var bt = (buttons[b].innerText || '').trim().toLowerCase();
                        if (bt === 'skip' || bt === 'skip ad' || bt === 'skip ads') {
                            buttons[b].click();
                        }
                    }
                }

                var videos = document.querySelectorAll('video');
                var playing = false;
                for (var v = 0; v < videos.length; v++) {
                    var vid = videos[v];
                    vid.muted = true;
                    if (vid.paused) {
                        var p = vid.play();
                        if (p && typeof p.catch === 'function') p.catch(function(){});
                    } else {
                        playing = true;
                    }
                }
                if (!playing) {
                    var playBtn = document.querySelector('.ytp-large-play-button, button[aria-label="Play"], button[aria-label="Play video"], .html5-video-player');
                    if (playBtn) playBtn.click();
                }
                return playing ? 'playing' : 'triggered';
            } catch (e) {
                return 'error';
            }
        })();
    """
}
