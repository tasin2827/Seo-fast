package com.example.automation

object SeoFastJsScripts {

    /**
     * Spoofs Page Visibility API on ytViewerWebView so YouTube / video players
     * never pause when the screen is off or another WebView tab is focused.
     */
    const val PAGE_VISIBILITY_SPOOF_JS = """
        (function() {
            try {
                Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                Object.defineProperty(document, 'webkitHidden', { get: function() { return false; }, configurable: true });
                Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
                document.hasFocus = function() { return true; };
                if (!window.__sfVisSpoofed) {
                    window.__sfVisSpoofed = true;
                    window.addEventListener('visibilitychange', function(e) { e.stopImmediatePropagation(); }, true);
                    document.addEventListener('visibilitychange', function(e) { e.stopImmediatePropagation(); }, true);
                }
            } catch (e) {}
        })();
    """

    const val SCRAPE_BALANCE_JS = """
        (function() {
            try {
                var priority = document.querySelectorAll('#main_balans, .balans, [class*="balans"], [class*="balance"], a[href*="money"], header b, header span, .topbar b, .user_info b');
                for (var i = 0; i < priority.length; i++) {
                    var t = (priority[i].innerText || '').trim();
                    if (/^\d+(?:[.,]\d+)?\s*(?:руб\.?|₽|RUB)/i.test(t) && t.length <= 24) {
                        return t;
                    }
                }
                return '';
            } catch (e) { return ''; }
        })();
    """

    /**
     * STATE 1 & 2 (Bottom-Up ID: Anchor Finder — 100% CSS-Independent):
     * 1) Walks all leaf/small elements matching /ID:\s*\d{4,}/i.
     * 2) Walks up 1..5 parentElement levels to find the smallest ancestor <tr> or <div> whose
     *    innerText also contains /(\d+)\s*(?:сек|sec)/i, excludes pinned app-install tasks,
     *    and has bounding height in (20px, 320px).
     * 3) Deduplicates matched rows and locates the blue clickable task title in the left 70%
     *    above the ID: line (ignoring right-side i / ! / icon buttons and metadata).
     * 4) Scrolls title into viewport center, clicks ONCE, and returns {found, seconds, title, x, y}.
     */
    const val FIND_AND_CLICK_FIRST_YT_TASK_JS = """
        (function() {
            try {
                var href = (window.location.href || '').toLowerCase();
                var passInput = document.querySelector('input[type="password"]');
                var passVisible = false;
                if (passInput) {
                    var pr = passInput.getBoundingClientRect();
                    var pst = window.getComputedStyle(passInput);
                    passVisible = pr.height > 0 && pr.width > 0 && pst.display !== 'none' && pst.visibility !== 'hidden';
                }

                // Scrape top-right balance badge
                var balance = '';
                var balEls = document.querySelectorAll('#main_balans, .balans, [class*="balans"], [class*="balance"], a[href*="money"], header b, header span, .topbar b, .user_info b');
                for (var b = 0; b < balEls.length; b++) {
                    var bt = (balEls[b].innerText || '').trim();
                    if (/^\d+(?:[.,]\d+)?\s*(?:руб\.?|₽|RUB)/i.test(bt) && bt.length <= 24) {
                        balance = bt;
                        break;
                    }
                }

                var idRegex = /ID:\s*\d{4,}/i;
                var secRegex = /(\d+)\s*(?:сек|sec)/i;

                function isExcludedRow(txt) {
                    var low = (txt || '').toLowerCase();
                    return low.indexOf('установка приложений') !== -1 ||
                           low.indexOf('package install') !== -1 ||
                           low.indexOf('[задание]') !== -1 ||
                           low.indexOf('уст. приложений') !== -1;
                }

                function isVisibleEl(el) {
                    if (!el) return false;
                    var r = el.getBoundingClientRect();
                    if (r.width <= 0 || r.height <= 0) return false;
                    var st = window.getComputedStyle(el);
                    return st.display !== 'none' && st.visibility !== 'hidden' && parseFloat(st.opacity) !== 0;
                }

                // Step 1: Walk leaf/small elements matching /ID:\s*\d{4,}/i
                var leafCandidates = document.querySelectorAll('span, div, td, p, a, font, b, strong');
                var idNodes = [];
                for (var i = 0; i < leafCandidates.length; i++) {
                    var el = leafCandidates[i];
                    var txt = (el.innerText || el.textContent || '').trim();
                    if (!txt || txt.length > 100) continue;
                    if (!idRegex.test(txt)) continue;
                    // Prefer leaf/innermost element so we don't start on a wrapper
                    var hasMatchingChild = false;
                    var children = el.querySelectorAll('span, div, td, p, a, font, b, strong');
                    for (var c = 0; c < children.length; c++) {
                        var cTxt = (children[c].innerText || children[c].textContent || '').trim();
                        if (cTxt && idRegex.test(cTxt)) {
                            hasMatchingChild = true;
                            break;
                        }
                    }
                    if (!hasMatchingChild && isVisibleEl(el)) {
                        idNodes.push(el);
                    }
                }

                // Step 2: Walk up 1..5 levels from each ID: element to find smallest ancestor row (tr or div)
                var rowEntries = [];
                var seenRows = [];
                for (var n = 0; n < idNodes.length; n++) {
                    var idEl = idNodes[n];
                    var bestAncestor = null;
                    var bestArea = 1e12;
                    var p = idEl.parentElement;
                    for (var lvl = 1; lvl <= 5 && p; lvl++, p = p.parentElement) {
                        var tag = (p.tagName || '').toUpperCase();
                        if (tag !== 'TR' && tag !== 'DIV') continue;
                        var pRect = p.getBoundingClientRect();
                        if (pRect.height <= 20 || pRect.height >= 320 || pRect.width < 120) continue;
                        if (!isVisibleEl(p)) continue;
                        var pText = (p.innerText || '').trim();
                        if (!pText || isExcludedRow(pText)) continue;
                        if (!secRegex.test(pText)) continue;
                        var area = pRect.width * pRect.height;
                        if (area < bestArea) {
                            bestArea = area;
                            bestAncestor = p;
                        }
                    }
                    if (bestAncestor && seenRows.indexOf(bestAncestor) === -1) {
                        seenRows.push(bestAncestor);
                        var secMatch = (bestAncestor.innerText || '').match(secRegex);
                        var secs = secMatch ? parseInt(secMatch[1], 10) : 20;
                        rowEntries.push({
                            row: bestAncestor,
                            idEl: idEl,
                            seconds: (isNaN(secs) || secs <= 0) ? 20 : secs
                        });
                    }
                }

                // Filter out any outer container that accidentally wraps another matched row
                var rows = [];
                for (var rIdx = 0; rIdx < rowEntries.length; rIdx++) {
                    var candidate = rowEntries[rIdx];
                    var containsOther = false;
                    for (var oIdx = 0; oIdx < rowEntries.length; oIdx++) {
                        if (rIdx !== oIdx && candidate.row.contains(rowEntries[oIdx].row)) {
                            containsOther = true;
                            break;
                        }
                    }
                    if (!containsOther) {
                        rows.push(candidate);
                    }
                }

                if (rows.length === 0) {
                    var debugText = ((document.body ? document.body.innerText : '') || '').replace(/\s+/g, ' ').slice(0, 260);
                    if (href.indexOf('login') !== -1 || href.indexOf('auth') !== -1 || passVisible) {
                        return JSON.stringify({
                            status: 'login',
                            found: false,
                            rowCount: 0,
                            balance: balance,
                            debugUrl: window.location.href || '',
                            debugText: debugText
                        });
                    }
                    return JSON.stringify({
                        status: document.readyState === 'complete' ? 'empty' : 'loading',
                        found: false,
                        rowCount: 0,
                        readyState: document.readyState || '',
                        balance: balance,
                        debugUrl: window.location.href || '',
                        debugText: debugText
                    });
                }

                // Step 3: Locate the blue task title inside the first matched video row
                var first = rows[0];
                var firstRow = first.row;
                var firstIdEl = first.idEl;
                var rowRect = firstRow.getBoundingClientRect();
                var idRect = firstIdEl.getBoundingClientRect();

                function isBadTitleText(lText) {
                    if (!lText) return true;
                    if (/^ID:/i.test(lText) || /ID:\s*\d{4,}/i.test(lText)) return true;
                    if (/^\[\d+\]$/.test(lText)) return true;
                    if (/^(жалоб|скрыть|report|hide|new|vip|premium|\?|!|i|x)$/i.test(lText)) return true;
                    if (/\d+\s*(?:сек|sec|руб)/i.test(lText) || /\+\d*\s*балл/i.test(lText)) return true;
                    return false;
                }

                var clickables = firstRow.querySelectorAll('a, span[onclick], div[onclick], [onclick], .surf_ckick, [style*="cursor"]');
                var bestLink = null;
                var bestScore = -10000;

                for (var k = 0; k < clickables.length; k++) {
                    var lk = clickables[k];
                    if (lk === firstIdEl || lk.contains(firstIdEl)) continue;
                    var lr = lk.getBoundingClientRect();
                    if (lr.width <= 4 || lr.height <= 4) continue;
                    if (lr.width <= 22 && lr.height <= 22) continue; // Skip tiny right-side icon buttons
                    if (!isVisibleEl(lk)) continue;

                    var lText = (lk.innerText || '').trim();
                    if (isBadTitleText(lText)) continue;

                    var onclk = (lk.getAttribute('onclick') || '').toLowerCase();
                    var lhref = (lk.getAttribute('href') || '').toLowerCase();
                    if (onclk.indexOf('zhalob') !== -1 || onclk.indexOf('hide') !== -1 || lhref.indexOf('zhalob') !== -1) continue;

                    var score = 0;
                    if (lr.left < rowRect.left + rowRect.width * 0.70) score += 100;
                    if (lr.top < idRect.top + 4) score += 50;
                    if (lk.tagName === 'A' || lk.hasAttribute('onclick')) score += 20;
                    if (lText.length >= 2) score += 10;
                    if (score > bestScore) {
                        bestScore = score;
                        bestLink = lk;
                    }
                }

                // Fallback: closest a / [onclick] near text above ID:
                if (!bestLink) {
                    var textEls = firstRow.querySelectorAll('span, div, p, a, b, strong, font');
                    for (var t = 0; t < textEls.length; t++) {
                        var te = textEls[t];
                        if (te === firstIdEl || te.contains(firstIdEl)) continue;
                        var tr = te.getBoundingClientRect();
                        if (tr.width <= 22 && tr.height <= 22) continue;
                        if (tr.left >= rowRect.left + rowRect.width * 0.70) continue;
                        if (tr.top >= idRect.top + 4) continue;
                        var tTxt = (te.innerText || '').trim();
                        if (isBadTitleText(tTxt)) continue;
                        var cand = te.closest('a, [onclick]') || te.querySelector('a, [onclick]') || te;
                        bestLink = cand;
                        break;
                    }
                }

                if (bestLink) {
                    var titleText = (bestLink.innerText || '').trim();
                    try {
                        bestLink.scrollIntoView({ block: 'center', behavior: 'instant' });
                    } catch (scrollErr) {
                        bestLink.scrollIntoView({ block: 'center' });
                    }
                    var rect = bestLink.getBoundingClientRect();
                    var cx = rect.left + rect.width / 2.0;
                    var cy = rect.top + rect.height / 2.0;
                    bestLink.click();
                    return JSON.stringify({
                        status: 'clicked',
                        found: true,
                        rowCount: rows.length,
                        seconds: first.seconds,
                        title: titleText.substring(0, 80),
                        x: cx,
                        y: cy,
                        balance: balance
                    });
                }

                var dbgText = ((document.body ? document.body.innerText : '') || '').replace(/\s+/g, ' ').slice(0, 260);
                return JSON.stringify({
                    status: 'empty',
                    found: false,
                    rowCount: rows.length,
                    balance: balance,
                    debugUrl: window.location.href || '',
                    debugText: dbgText
                });
            } catch (err) {
                return JSON.stringify({
                    status: 'error',
                    found: false,
                    rowCount: 0,
                    message: String(err),
                    debugUrl: window.location.href || '',
                    debugText: ''
                });
            }
        })();
    """

    /**
     * Checks whether the inline 'Кликните по кружочку...' / 'circle' verification box has appeared.
     */
    const val CHECK_CIRCLE_BOX_APPEARED_JS = """
        (function() {
            try {
                var bodyTxt = (document.body ? document.body.innerText : '') || '';
                if (/кружоч/i.test(bodyTxt) || /click\s+the\s+circle/i.test(bodyTxt)) {
                    return JSON.stringify({ appeared: true });
                }
                return JSON.stringify({ appeared: false });
            } catch (e) {
                return JSON.stringify({ appeared: false });
            }
        })();
    """

    /**
     * STATE 3: Ultra-fast detection & synchronous click of the moving purple/magenta circle
     * inside the inline 'Кликните по кружочку...' box.
     * Clicks synchronously inside the SAME JS call AND returns rect center (cx, cy)
     * for instant native MotionEvent retry/fallback while the circle is moving.
     */
    const val DETECT_AND_CLICK_CIRCLE_JS = """
        (function(shouldClick) {
            try {
                // Locate the deepest/smallest element containing the 'Кликните по кружочку...' magenta bar
                var barEl = null;
                var bestArea = 1e12;
                var all = document.querySelectorAll('div, span, p, td, b, strong');
                for (var i = 0; i < all.length; i++) {
                    var el = all[i];
                    var txt = (el.innerText || '').trim();
                    if (txt.length > 0 && txt.length < 140 && (/кружоч/i.test(txt) || /click\s+the\s+circle/i.test(txt))) {
                        var rect = el.getBoundingClientRect();
                        var area = rect.width * rect.height;
                        if (rect.width > 40 && rect.height > 12 && area < bestArea) {
                            bestArea = area;
                            barEl = el;
                        }
                    }
                }

                // Fallback: look for magenta header bar if text node is split
                if (!barEl) {
                    for (var j = 0; j < all.length; j++) {
                        var st = window.getComputedStyle(all[j]);
                        var bg = st.backgroundColor || '';
                        if (bg.indexOf('rgb(') !== -1) {
                            var nums = bg.match(/\d+/g);
                            if (nums && nums.length >= 3) {
                                var r = parseInt(nums[0], 10), g = parseInt(nums[1], 10), b = parseInt(nums[2], 10);
                                if (r > 130 && b > 100 && g < 90 && all[j].getBoundingClientRect().width > 100) {
                                    barEl = all[j];
                                    break;
                                }
                            }
                        }
                    }
                }

                if (!barEl) return JSON.stringify({ found: false });

                // Promote narrow centered text span/bold tag up to the full magenta header bar
                for (var up = 0; up < 3 && barEl.parentElement; up++) {
                    var p = barEl.parentElement;
                    var pTxt = (p.innerText || '').trim();
                    var pRect = p.getBoundingClientRect();
                    var bRectNow = barEl.getBoundingClientRect();
                    if (pTxt.length < 140 && pRect.height <= 56 && pRect.width >= bRectNow.width) {
                        var pBg = window.getComputedStyle(p).backgroundColor || '';
                        var isInline = /^(SPAN|B|STRONG|P|FONT)$/i.test(barEl.tagName);
                        if (isInline || pBg.indexOf('rgb(') !== -1) {
                            barEl = p;
                        } else {
                            break;
                        }
                    } else {
                        break;
                    }
                }

                var barRect = barEl.getBoundingClientRect();
                var box = barEl.parentElement || barEl;
                if (box.getBoundingClientRect().height < barRect.height + 24 && box.parentElement) {
                    box = box.parentElement;
                }

                function findCircleCandidate(scopeRoot) {
                    var items = scopeRoot.querySelectorAll('a, div, span, img, svg, canvas, button, input[type="button"], input[type="image"]');
                    var candidate = null;
                    var bestScore = -1;
                    for (var k = 0; k < items.length; k++) {
                        var c = items[k];
                        if (c === barEl || c.contains(barEl)) continue;
                        var cr = c.getBoundingClientRect();
                        if (cr.width < 10 || cr.width > 64 || cr.height < 10 || cr.height > 64) continue;
                        if (Math.abs(cr.width - cr.height) > 12) continue;
                        if (cr.left < barRect.left - 20 || cr.right > barRect.right + 20) continue;
                        if (cr.top < barRect.bottom - 6 || cr.bottom > barRect.bottom + 180) continue;

                        var cst = window.getComputedStyle(c);
                        if (cst.display === 'none' || cst.visibility === 'hidden' || parseFloat(cst.opacity) === 0) continue;

                        var br = cst.borderRadius || '';
                        var bgc = cst.backgroundColor || '';
                        var tag = c.tagName.toLowerCase();
                        var hasAction = c.hasAttribute('onclick') || c.hasAttribute('href') || tag === 'a' || tag === 'button' || cst.cursor === 'pointer';

                        var score = 0;
                        if (br.indexOf('%') !== -1 || (parseFloat(br) >= cr.width * 0.35)) score += 3;
                        if (tag === 'svg' || tag === 'img' || tag === 'canvas') score += 2;
                        if (hasAction) score += 2;
                        if (bgc.indexOf('rgb') !== -1 && bgc !== 'rgba(0, 0, 0, 0)') {
                            score += 2;
                            var cNums = bgc.match(/\d+/g);
                            if (cNums && cNums.length >= 3) {
                                var crCol = parseInt(cNums[0], 10), cgCol = parseInt(cNums[1], 10), cbCol = parseInt(cNums[2], 10);
                                if (crCol > 100 && cbCol > 100 && cgCol < 110) score += 6;
                            }
                        }

                        if (score > bestScore) {
                            bestScore = score;
                            candidate = c;
                        }
                    }
                    return candidate;
                }

                var best = findCircleCandidate(box);
                if (!best) {
                    best = findCircleCandidate(document);
                }

                if (!best) return JSON.stringify({ found: false });

                var brRect = best.getBoundingClientRect();
                var cx = brRect.left + brRect.width / 2.0;
                var cy = brRect.top + brRect.height / 2.0;

                if (shouldClick) {
                    var clickTarget = best.closest('a, button, [onclick]') || best;
                    if (typeof clickTarget.click === 'function') {
                        clickTarget.click();
                    } else {
                        clickTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                    }
                }

                return JSON.stringify({
                    found: true,
                    clicked: !!shouldClick,
                    cx: cx,
                    cy: cy
                });
            } catch (e) {
                return JSON.stringify({ found: false, error: String(e) });
            }
        })
    """

    /**
     * STATE 4 (Tab 2): Click Video Play Button (handles direct <video> OR cross-origin YouTube <iframe> center).
     */
    const val PLAY_VIDEO_OR_LOCATE_IFRAME_JS = """
        (function() {
            try {
                var v = document.querySelector('video');
                if (v) {
                    if (!v.paused && v.currentTime > 0) {
                        return JSON.stringify({ status: 'playing' });
                    }
                    try {
                        v.muted = true;
                        var p = v.play();
                        if (p && p.catch) p.catch(function(){});
                        return JSON.stringify({ status: 'played_video' });
                    } catch (err) {}
                }

                // Cross-origin YouTube / embed iframe (e.g. fru.blogspot.com)
                var iframes = document.querySelectorAll('iframe');
                var bestIframe = null;
                var bestArea = 0;
                for (var i = 0; i < iframes.length; i++) {
                    var fr = iframes[i];
                    var src = (fr.getAttribute('src') || '').toLowerCase();
                    var rect = fr.getBoundingClientRect();
                    if (rect.width < 180 || rect.height < 120) continue;
                    var area = rect.width * rect.height;
                    if (src.indexOf('youtube') !== -1 || src.indexOf('youtu.be') !== -1 || src.indexOf('player') !== -1 || area > bestArea) {
                        bestArea = area;
                        bestIframe = fr;
                        if (src.indexOf('youtube') !== -1 || src.indexOf('youtu.be') !== -1) break;
                    }
                }

                if (bestIframe) {
                    var ir = bestIframe.getBoundingClientRect();
                    return JSON.stringify({
                        status: 'tap_iframe',
                        cx: ir.left + ir.width / 2.0,
                        cy: ir.top + ir.height / 2.0
                    });
                }

                // Fallback play button icon
                var playBtns = document.querySelectorAll('.ytp-large-play-button, button[aria-label*="Play"], [class*="play"]');
                for (var k = 0; k < playBtns.length; k++) {
                    var pb = playBtns[k];
                    var pr = pb.getBoundingClientRect();
                    if (pr.width > 16 && pr.height > 16) {
                        pb.click();
                        return JSON.stringify({ status: 'tap_iframe', cx: pr.left + pr.width / 2.0, cy: pr.top + pr.height / 2.0 });
                    }
                }

                return JSON.stringify({ status: 'waiting_player' });
            } catch (e) {
                return JSON.stringify({ status: 'error', message: String(e) });
            }
        })();
    """

    /**
     * STATE 4 Ad Skipper: detects YouTube player skip button via getBoundingClientRect() (never offsetParent!),
     * strictly BELOW 115px so it NEVER clicks SEO-FAST's own top-right 'Пропустить' (skip task) button!
     */
    const val AD_SKIPPER_JS = """
        (function() {
            try {
                var selectors = '.ytp-skip-ad-button, .ytp-ad-skip-button, .ytp-ad-skip-button-modern';
                var list = document.querySelectorAll(selectors);
                for (var i = 0; i < list.length; i++) {
                    var el = list[i];
                    var r = el.getBoundingClientRect();
                    if (r.width > 10 && r.height > 10 && r.top >= 115) {
                        el.click();
                        return JSON.stringify({ skipped: true, cx: r.left + r.width / 2.0, cy: r.top + r.height / 2.0 });
                    }
                }
                var btns = document.querySelectorAll('button, a, div[role="button"]');
                for (var j = 0; j < btns.length; j++) {
                    var b = btns[j];
                    var br = b.getBoundingClientRect();
                    if (br.width <= 10 || br.height <= 10 || br.top < 115) continue;
                    var txt = (b.innerText || '').trim();
                    if (/^(skip|skip ad|skip ads|пропустить)$/i.test(txt)) {
                        b.click();
                        return JSON.stringify({ skipped: true, cx: br.left + br.width / 2.0, cy: br.top + br.height / 2.0 });
                    }
                }
                return JSON.stringify({ skipped: false });
            } catch (e) {
                return JSON.stringify({ skipped: false });
            }
        })();
    """

    /**
     * STATE 4 & 5 Top Bar Inspector (Tab 2 fru.blogspot.com):
     * Reads the top bar (0px-130px) to tell whether:
     * - needsPlay: 'Запустите видео' is still shown (video hasn't started counting down yet)
     * - remainingSec: live countdown number in top-left badge
     * - nextVideoReady: 'Смотреть следующее видео' bar is ready to click
     * - errorShown: 'Ошибка запроса' appeared
     */
    const val CHECK_VIEWER_TOP_BAR_STATUS_JS = """
        (function() {
            try {
                var bodyTxt = (document.body ? document.body.innerText : '') || '';
                if (/Ошибка\s+запроса/i.test(bodyTxt)) {
                    return JSON.stringify({ errorShown: true, needsPlay: false, nextVideoReady: false, remainingSec: -1 });
                }
                var topText = '';
                var remainingSec = -1;
                var els = document.querySelectorAll('a, button, div, span, b, strong');
                for (var i = 0; i < els.length; i++) {
                    var r = els[i].getBoundingClientRect();
                    if (r.top < 0 || r.top > 130 || r.width <= 4 || r.height <= 4) continue;
                    var t = (els[i].innerText || '').trim();
                    if (!t || t.length > 160) continue;
                    topText += ' ' + t;
                    if (/^\d{1,3}$/.test(t) && r.left < 180) {
                        var n = parseInt(t, 10);
                        if (!isNaN(n)) remainingSec = n;
                    }
                }
                var nextReady = /Смотреть\s+следующее\s+видео/i.test(topText) || /следующее\s+видео/i.test(topText) || /Подтвердить\s+просмотр/i.test(topText);
                var needsPlay = /Запустите\s+видео/i.test(topText) || /Start\s+video/i.test(topText);
                return JSON.stringify({
                    errorShown: false,
                    needsPlay: needsPlay,
                    nextVideoReady: nextReady,
                    remainingSec: remainingSec
                });
            } catch (e) {
                return JSON.stringify({ errorShown: false, needsPlay: false, nextVideoReady: false, remainingSec: -1 });
            }
        })();
    """

    /**
     * STATE 5 (Tab 2): Look in top header area (0px-130px) ONLY for 'Смотреть следующее видео'
     * and click ONCE ONLY (never double-click to avoid 'Ошибка запроса').
     */
    const val CLICK_TOP_NEXT_VIDEO_BAR_JS = """
        (function() {
            try {
                var bodyTxt = (document.body ? document.body.innerText : '') || '';
                var errorShown = /Ошибка\s+запроса/i.test(bodyTxt);
                if (errorShown) {
                    return JSON.stringify({ clicked: false, waiting: false, errorShown: true });
                }

                var candidates = document.querySelectorAll('a, button, div, span, input[type="button"], input[type="submit"]');
                var best = null;

                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var rect = el.getBoundingClientRect();
                    if (rect.width < 40 || rect.height < 16) continue;
                    if (rect.top < 0 || rect.top > 130) continue;

                    var txt = (el.innerText || el.value || '').trim();
                    if (!txt) continue;

                    if (/Смотреть\s+следующее\s+видео/i.test(txt) || /следующее\s+видео/i.test(txt) || /Подтвердить\s+просмотр/i.test(txt)) {
                        best = el;
                        if (el.tagName === 'A' || el.tagName === 'BUTTON' || el.hasAttribute('onclick')) break;
                    }
                }

                if (best) {
                    var r = best.getBoundingClientRect();
                    var confirmTarget = best.closest('a, button, [onclick]') || best;
                    if (typeof confirmTarget.click === 'function') {
                        confirmTarget.click();
                    } else {
                        confirmTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
                    }
                    return JSON.stringify({
                        clicked: true,
                        cx: r.left + r.width / 2.0,
                        cy: r.top + r.height / 2.0,
                        errorShown: false
                    });
                }

                // Check if top bar still shows countdown seconds
                var topTimer = false;
                for (var j = 0; j < candidates.length; j++) {
                    var tr = candidates[j].getBoundingClientRect();
                    if (tr.top >= 0 && tr.top <= 130 && tr.width > 10 && tr.height > 10) {
                        var ttxt = (candidates[j].innerText || '').trim();
                        if (/^\d{1,3}$/.test(ttxt) || /осталось|wait|секунд|ждите/i.test(ttxt)) {
                            topTimer = true;
                            break;
                        }
                    }
                }

                return JSON.stringify({
                    clicked: false,
                    waiting: topTimer,
                    errorShown: false
                });
            } catch (e) {
                return JSON.stringify({ clicked: false, error: String(e) });
            }
        })();
    """

    /**
     * Universal Captcha Detector:
     * Detects visible reCAPTCHA, hCaptcha, Cloudflare Turnstile/Challenge, Yandex SmartCaptcha,
     * or image/math captcha prompts — EXPLICITLY EXCLUDING SEO-FAST's moving purple circle ('кружоч').
     */
    const val UNIVERSAL_CAPTCHA_DETECTOR_JS = """
        (function() {
            try {
                function isVisible(el) {
                    if (!el) return false;
                    var r = el.getBoundingClientRect();
                    if (r.width < 12 || r.height < 12) return false;
                    var st = window.getComputedStyle(el);
                    return st.display !== 'none' && st.visibility !== 'hidden' && parseFloat(st.opacity) > 0.05;
                }

                var selectors = [
                    'iframe[src*="recaptcha"]',
                    '.g-recaptcha',
                    'iframe[src*="hcaptcha"]',
                    '.h-captcha',
                    'iframe[src*="challenges.cloudflare.com"]',
                    '.cf-turnstile',
                    '#cf-challenge-running',
                    'iframe[src*="smartcaptcha"]',
                    '.SmartCaptcha-Overlay',
                    'img[src*="captcha"]'
                ];

                for (var i = 0; i < selectors.length; i++) {
                    var els = document.querySelectorAll(selectors[i]);
                    for (var j = 0; j < els.length; j++) {
                        if (isVisible(els[j])) {
                            return JSON.stringify({ detected: true, kind: selectors[i] });
                        }
                    }
                }

                var bodyText = (document.body ? document.body.innerText : '') || '';
                if (/кружоч/i.test(bodyText)) {
                    return JSON.stringify({ detected: false });
                }

                if (/checking\s+your\s+browser|verify\s+you\s+are\s+human|я\s+не\s+робот|введите\s+капчу|подтвердите,\s+что\s+вы\s+не\s+робот/i.test(bodyText)) {
                    var title = (document.title || '').toLowerCase();
                    if (title.indexOf('just a moment') !== -1 || title.indexOf('attention required') !== -1 || bodyText.length < 2500) {
                        return JSON.stringify({ detected: true, kind: 'text_challenge' });
                    }
                }

                return JSON.stringify({ detected: false });
            } catch (e) {
                return JSON.stringify({ detected: false });
            }
        })();
    """
}
